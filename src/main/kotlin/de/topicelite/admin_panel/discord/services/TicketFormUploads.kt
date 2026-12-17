package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.utils.FileUpload
import java.util.concurrent.CompletableFuture

/**
 * Form files uploaded anew per ticket. They are held fully in memory until sent; anything beyond that
 * is only mentioned by name.
 */
private const val REUPLOAD_MAX_TOTAL_BYTES = 25L * 1024 * 1024

/** File names are free; capped because `sendMessage` throws above 2000 characters. */
private const val MISSING_FILES_TEXT_MAX = 1500

/**
 * Brings the ticket form answers fully into the ticket and so into the transcript: shortened answers as
 * their own message, files from upload fields re-uploaded. All asynchronous via `queue()`; the JDA event
 * thread does not wait.
 */
internal class TicketFormUploads(private val guild: () -> Guild, private val bot: BotTexts) {

    private val logger = logger()

    /** Answers the opening message shows shortened, sent afterwards in full and without pings. */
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
     * Modal attachments only live under signed, expiring CDN URLs; a link would be dead after days. Hence
     * download them (common pool) and upload them as a separate message.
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
        // `handle` instead of `whenComplete`: `loaded` handles single failed downloads,
        // `exceptionally` should only report errors from this callback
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

/** Distribution of the form files over budget and messages. Pure logic. */
internal object TicketUploadPlan {

    data class BudgetSplit<T>(val fitting: List<T>, val rejected: List<T>, val remaining: Long)

    /** Takes in order what is individually ≤ [maxEach] and still fits into [budget]. */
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

    /** Distributes in order over messages with at most [maxFiles] files and [maxBytes] in total. */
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

    /** " (2/3)" for several parts, otherwise empty. */
    fun partSuffix(index: Int, count: Int): String = if (count > 1) " (${index + 1}/$count)" else ""
}
