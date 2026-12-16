package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.utils.FileUpload
import java.util.concurrent.CompletableFuture

/**
 * Formular-Dateien, die je Ticket neu hochgeladen werden. Sie liegen bis zum Senden komplett im
 * Speicher; was darüber hinausgeht, wird nur beim Namen genannt.
 */
private const val REUPLOAD_MAX_TOTAL_BYTES = 25L * 1024 * 1024

/** Dateinamen sind frei wählbar — gekappt, weil `sendMessage` über 2000 Zeichen wirft. */
private const val MISSING_FILES_TEXT_MAX = 1500

/**
 * Bringt die Antworten des Ticket-Formulars vollständig ins Ticket und damit ins Transcript:
 * gekürzte Antworten als eigene Nachricht, Dateien aus Upload-Feldern neu hochgeladen.
 * Alles asynchron per `queue()`, der JDA-Event-Thread wartet nicht.
 */
internal class TicketFormUploads(private val guild: () -> Guild, private val bot: BotTexts) {

    private val logger = logger()

    /** Antworten, die die Eröffnungsnachricht gekürzt zeigt, vollständig und ohne Pings hinterher. */
    fun sendFullAnswers(channel: TextChannel, answers: List<TicketFormAnswer>) {
        answers.forEach { answer ->
            val parts = TicketModalForm.splitText(answer.value, TicketModalForm.FULL_ANSWER_CHUNK)
            parts.forEachIndexed { index, part ->
                val head = bot.get("bot.tickets.upload.full-answer", answer.field.label) + TicketUploadPlan.partSuffix(index, parts.size)
                channel.sendMessage("$head\n$part")
                    .setAllowedMentions(emptyList())
                    .queue(null) { logger.warn("Ticket {}: full answer not sent: {}", channel.id, it.message) }
            }
        }
    }

    /**
     * Die Anhänge eines Modals liegen nur unter signierten, ablaufenden CDN-Adressen — ein Link wäre
     * nach Tagen tot. Deshalb herunterladen (Common-Pool) und als eigene Nachricht hochladen.
     */
    fun reuploadAttachments(channel: TextChannel, answers: List<TicketFormAnswer>) {
        val maxBytes = guild().maxFileSize
        var budget = REUPLOAD_MAX_TOTAL_BYTES
        answers.filter { it.attachments.isNotEmpty() }.forEach { answer ->
            val split = TicketUploadPlan.withinBudget(answer.attachments, { it.size.toLong() }, maxBytes, budget)
            budget = split.remaining
            reupload(channel, answer.field.label, split.fitting, split.rejected, maxBytes)
        }
    }

    private fun reupload(
        channel: TextChannel,
        label: String,
        fitting: List<Message.Attachment>,
        tooLarge: List<Message.Attachment>,
        maxBytes: Long,
    ) {
        val downloads = fitting.map { download(it) }
        // `handle` statt `whenComplete`: einzelne fehlgeschlagene Downloads behandelt `loaded`,
        // `exceptionally` soll nur Fehler aus diesem Rückruf melden
        CompletableFuture.allOf(*downloads.toTypedArray()).handle { _, _ ->
            val failed = fitting.filterIndexed { i, _ -> downloads[i].isCompletedExceptionally }
            val missing = (tooLarge + failed).map { it.fileName }
            sendFiles(channel, label, loaded(channel, downloads), missing, maxBytes)
        }.exceptionally { e ->
            logger.warn("Ticket {}: form attachments not carried over: {}", channel.id, e.message)
        }
    }

    private fun download(attachment: Message.Attachment): CompletableFuture<Pair<String, ByteArray>> =
        attachment.proxy.download()
            .thenApplyAsync { stream -> stream.use { it.readBytes() } }
            .thenApply { bytes -> attachment.fileName to bytes }

    private fun loaded(channel: TextChannel, downloads: List<CompletableFuture<Pair<String, ByteArray>>>) =
        downloads.mapNotNull { future ->
            runCatching { future.join() }
                .onFailure { logger.warn("Ticket {}: form attachment not loaded: {}", channel.id, it.message) }
                .getOrNull()
        }

    private fun sendFiles(channel: TextChannel, label: String, files: List<Pair<String, ByteArray>>, missing: List<String>, maxBytes: Long) {
        val notTransferred = "\n" + bot.get("bot.tickets.upload.not-transferred", missing.joinToString(", ").take(MISSING_FILES_TEXT_MAX))
        val chunks = TicketUploadPlan.chunk(files, { it.second.size.toLong() }, Message.MAX_FILE_AMOUNT, maxBytes)
        chunks.forEachIndexed { index, chunk ->
            val text = buildString {
                append("📎 **").append(label).append("**").append(TicketUploadPlan.partSuffix(index, chunks.size))
                if (index == chunks.lastIndex && missing.isNotEmpty()) append(notTransferred)
            }
            channel.sendMessage(text)
                .setAllowedMentions(emptyList())
                .addFiles(chunk.map { (name, bytes) -> FileUpload.fromData(bytes, name) })
                .queue(null) { logger.warn("Ticket {}: attachments not uploaded: {}", channel.id, it.message) }
        }
        if (chunks.isEmpty() && missing.isNotEmpty()) {
            channel.sendMessage("📎 **$label**$notTransferred")
                .setAllowedMentions(emptyList())
                .queue(null) { logger.warn("Ticket {}: attachment notice not sent: {}", channel.id, it.message) }
        }
    }
}

/** Aufteilung der Formular-Dateien auf Budget und Nachrichten — reine Logik. */
internal object TicketUploadPlan {

    data class BudgetSplit<T>(val fitting: List<T>, val rejected: List<T>, val remaining: Long)

    /** Nimmt der Reihe nach, was einzeln ≤ [maxEach] ist und noch ins [budget] passt. */
    fun <T> withinBudget(items: List<T>, size: (T) -> Long, maxEach: Long, budget: Long): BudgetSplit<T> {
        val fitting = mutableListOf<T>()
        val rejected = mutableListOf<T>()
        var remaining = budget
        items.forEach { item ->
            val bytes = size(item)
            if (bytes <= maxEach && bytes <= remaining) {
                fitting += item
                remaining -= bytes
            } else {
                rejected += item
            }
        }
        return BudgetSplit(fitting, rejected, remaining)
    }

    /** Verteilt der Reihe nach auf Nachrichten mit höchstens [maxFiles] Dateien und [maxBytes] zusammen. */
    fun <T> chunk(items: List<T>, size: (T) -> Long, maxFiles: Int, maxBytes: Long): List<List<T>> {
        val chunks = mutableListOf<MutableList<T>>()
        var chunkBytes = 0L
        items.forEach { item ->
            val current = chunks.lastOrNull()
            if (current == null || current.size >= maxFiles || chunkBytes + size(item) > maxBytes) {
                chunks.add(mutableListOf(item))
                chunkBytes = size(item)
            } else {
                current.add(item)
                chunkBytes += size(item)
            }
        }
        return chunks
    }

    /** „ (2/3)“ bei mehreren Teilen, sonst leer. */
    fun partSuffix(index: Int, count: Int): String = if (count > 1) " (${index + 1}/$count)" else ""
}
