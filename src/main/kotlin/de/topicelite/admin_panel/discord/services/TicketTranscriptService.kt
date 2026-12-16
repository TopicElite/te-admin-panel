package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.util.Base64

/** Speichert das Transcript eines Tickets als HTML-Datei, wenn es gelöscht wird (`tickets.md`). */
@Service
class TicketTranscriptService(
    private val ticketRepository: TicketRepository,
    private val dataDir: PanelDataDir,
    private val discordGateway: DiscordGateway,
    private val bot: BotTexts,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val log = LoggerFactory.getLogger(TicketTranscriptService::class.java)

    private val html = TicketTranscriptHtml(
        TranscriptMarkdown(
            memberName = { guild.getMemberById(it)?.effectiveName },
            channelName = { guild.getTextChannelById(it)?.name },
        ),
        embedAttachment = { embedAsDataUri(it) },
        bot = bot,
    )

    fun generateAndSave(ticket: Ticket): String? {
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: run {
            log.warn("TextChannel ${ticket.textChannelId} for ticket #${ticket.number} not found")
            return null
        }
        val messages = try {
            fetchAll(channel)
        } catch (e: Exception) {
            log.error("Error loading messages for ticket #${ticket.number}: ${e.message}", e)
            return null
        }
        return save(ticket, html.build(ticket, messages, loadThreadMessages(ticket)))
    }

    private fun save(ticket: Ticket, content: String): String? {
        val filePath = dataDir.transcripts.resolve("transcript-%04d-%d.html".format(ticket.number, ticket.id ?: 0L))
        return try {
            Files.createDirectories(filePath.parent)
            Files.writeString(filePath, content)
            val pathStr = filePath.toString()
            ticket.transcriptPath = pathStr
            ticketRepository.save(ticket)
            pathStr
        } catch (e: Exception) {
            log.error("Error saving transcript for ticket #${ticket.number}: ${e.message}", e)
            null
        }
    }

    /** Alle Nachrichten vom ersten an, seitenweise über Discords Verlaufs-API. */
    private fun fetchAll(channel: MessageChannel): List<Message> {
        val result = mutableListOf<Message>()
        var lastId = 0L
        while (true) {
            val history = if (lastId == 0L) channel.getHistoryFromBeginning(HISTORY_PAGE).complete()
            else channel.getHistoryAfter(lastId, HISTORY_PAGE).complete()
            val batch = history.retrievedHistory.reversed()
            result.addAll(batch)
            if (batch.size < HISTORY_PAGE) break
            lastId = batch.last().idLong
        }
        return result
    }

    /**
     * Nachrichten des internen Threads „🔒 Intern“. Fehlt der Thread oder ist er nicht lesbar,
     * bleibt der Abschnitt leer — das Transcript des Kanals entsteht trotzdem.
     */
    private fun loadThreadMessages(ticket: Ticket): List<Message> {
        val threadId = ticket.internalThreadId ?: return emptyList()
        return try {
            val thread = guild.getThreadChannelById(threadId)
                ?: guild.getTextChannelById(ticket.textChannelId)?.retrieveArchivedPrivateThreadChannels()?.complete()
                    ?.firstOrNull { it.idLong == threadId }
                ?: return emptyList()
            fetchAll(thread)
        } catch (e: Exception) {
            log.warn("Internal thread {} of ticket #{} not readable: {}", threadId, ticket.number, e.message)
            emptyList()
        }
    }

    /**
     * Anhang als `data:`-URI, damit das Transcript ohne die ablaufenden CDN-Adressen lesbar bleibt.
     * Der Content-Type kommt ungeprüft vom CDN und landet in einem `src`/`href`-Attribut → nur
     * schlichte MIME-Typen übernehmen, alles andere (Anführungszeichen, Leerzeichen …) verwerfen.
     */
    private fun embedAsDataUri(url: String): String? {
        return try {
            val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            val bytes = connection.inputStream.use { it.readBytes() }
            connection.disconnect()
            if (bytes.size > EMBED_MAX_BYTES) {
                log.warn("Attachment too large to embed (${bytes.size / 1024}KB): $url")
                return null
            }
            val contentType = connection.contentType?.substringBefore(';')?.trim()
                ?.takeIf { SAFE_MIME_TYPE.matches(it) } ?: "application/octet-stream"
            "data:$contentType;base64,${Base64.getEncoder().encodeToString(bytes)}"
        } catch (e: Exception) {
            log.warn("Could not embed attachment: $url — ${e.message}")
            null
        }
    }

    private companion object {
        const val HISTORY_PAGE = 100
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 15_000
        const val EMBED_MAX_BYTES = 8 * 1024 * 1024
        val SAFE_MIME_TYPE = Regex("""^[A-Za-z0-9.+-]+/[A-Za-z0-9.+-]+$""")
    }
}
