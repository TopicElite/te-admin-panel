package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.services.TranscriptMarkdown.Companion.escapeHtml
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.utils.HexColor
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.mediagallery.MediaGallery
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.MessageEmbed
import java.awt.Color
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private fun hex(color: Color): String = HexColor.of(color.rgb)

/**
 * Baut das Transcript eines Tickets als HTML im Discord-Dark-Theme. Namen sind frei wählbare
 * Discord-Anzeigenamen → alles Fremde wird escaped.
 *
 * ⚠️ Bewusst kein JavaScript: `UserController.getTicketTranscript` liefert es mit CSP-Sandbox ohne
 * Skripte aus. Bild-Zoom deshalb rein per CSS (`tabindex` + `:focus`).
 *
 * @param embedAttachment Anhang als `data:`-URI, `null` = nur verlinken
 * @param bot feste Beschriftungen in der Systemsprache
 */
internal class TicketTranscriptHtml(
    private val markdown: TranscriptMarkdown,
    private val embedAttachment: (url: String) -> String?,
    private val bot: BotTexts,
) {
    fun build(ticket: Ticket, messages: List<Message>, threadMessages: List<Message>): String = buildString {
        appendHead(ticket, messages.size, threadMessages.size)
        renderMessages(messages)
        if (threadMessages.isNotEmpty()) {
            appendLine("""    <div class="thread-head">${bot.get("bot.tickets.transcript.thread-head", threadMessages.size)}</div>""")
            renderMessages(threadMessages)
        }
        appendLine("""  </div>
</body>
</html>""")
    }

    private fun StringBuilder.appendHead(ticket: Ticket, messageCount: Int, threadCount: Int) {
        val number = TicketService.paddedNumber(ticket.number)
        val openerName = escapeHtml(ticket.openedBy.username.ifBlank { ticket.openedBy.discordIdLong.toString() })
        val openedAt = SystemTime.format(ticket.openedAt, TIME_PATTERN)
        val closedAt = ticket.closedAt?.let { SystemTime.format(it, TIME_PATTERN) } ?: "–"
        val closedBy = escapeHtml(ticket.closedBy?.username ?: "–")
        val closedReason = escapeHtml(ticket.closedReason ?: "–")
        val categoryLabel = escapeHtml(ticket.category.label)
        val threadNote = if (threadCount > 0) " · " + bot.get("bot.tickets.transcript.thread-note", threadCount) else ""
        appendLine("""<!DOCTYPE html>
<html lang="${bot.locale().language}">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>Ticket #$number — $categoryLabel</title>
  <style>
$STYLE
  </style>
</head>
<body>
  <div class="header">
    <h1>🎫 Ticket #$number</h1>
    <div class="meta">${bot.get("bot.tickets.transcript.opened-line", categoryLabel, openerName, openedAt)}</div>
    <div class="meta">${bot.get("bot.tickets.transcript.closed-line", closedAt, closedBy, closedReason)}</div>
    <div class="stats">${bot.get("bot.tickets.transcript.messages", messageCount)}$threadNote</div>
  </div>
  <div class="messages">""")
    }

    /** Gleicher Autor innerhalb von [CONTINUATION_MINUTES] = Fortsetzung ohne neuen Kopf. */
    private fun StringBuilder.renderMessages(messages: List<Message>) {
        var lastAuthorId = 0L
        var lastMessageTime: LocalDateTime? = null
        for (message in messages) {
            val msgTime = SystemTime.toLocal(SystemTime.fromInstant(message.timeCreated.toInstant()))
            val minutesSinceLast = lastMessageTime?.let { Duration.between(it, msgTime).toMinutes() } ?: Long.MAX_VALUE
            val isContinuation = message.author.idLong == lastAuthorId && minutesSinceLast < CONTINUATION_MINUTES

            if (isContinuation) {
                appendLine("""    <div class="message-group continuation">""")
                appendLine("""      <div class="message-content">""")
            } else {
                appendMessageHeader(message, msgTime)
            }
            if (message.contentRaw.isNotBlank()) {
                appendLine("""        <div class="message-text">${markdown.message(message.contentRaw)}</div>""")
            }
            message.embeds.forEach { appendEmbed(it) }
            message.components.filterIsInstance<Container>().forEach { appendContainer(it) }
            appendAttachments(message)
            appendReactions(message)
            appendLine("""      </div>""")
            appendLine("""    </div>""")

            lastAuthorId = message.author.idLong
            lastMessageTime = msgTime
        }
    }

    private fun StringBuilder.appendMessageHeader(message: Message, msgTime: LocalDateTime) {
        appendLine("""    <div class="message-group">""")
        val avatarUrl = message.author.effectiveAvatarUrl + AVATAR_SIZE
        appendLine("""      <img class="avatar" src="${escapeHtml(avatarUrl)}" alt="${escapeHtml(message.author.name)}">""")
        appendLine("""      <div class="message-content">""")
        val usernameColor = message.member?.colors?.primary?.let(::hex) ?: "#f2f3f5"
        val displayName = message.member?.effectiveName ?: message.author.name
        append("""        <div class="message-header">""")
        append("""<span class="username" style="color: $usernameColor">${escapeHtml(displayName)}</span>""")
        if (message.author.isBot) append("""<span class="bot-badge">BOT</span>""")
        append("""<span class="timestamp">${TIME_FORMAT.format(msgTime)}</span>""")
        appendLine("""</div>""")
    }

    private fun StringBuilder.appendEmbed(embed: MessageEmbed) {
        val borderColor = embed.color?.let(::hex) ?: DEFAULT_ACCENT
        appendLine("""        <div class="embed" style="border-left: 4px solid $borderColor">""")
        embed.title?.let { appendLine("""          <div class="embed-title">${escapeHtml(it)}</div>""") }
        embed.description?.let { appendLine("""          <div class="embed-description">${escapeHtml(it).replace("\n", "<br>")}</div>""") }
        for (field in embed.fields) {
            appendLine("""          <div class="embed-field">""")
            appendLine("""            <span class="field-name">${escapeHtml(field.name ?: "")}</span>""")
            appendLine("""            <span class="field-value">${escapeHtml(field.value ?: "").replace("\n", "<br>")}</span>""")
            appendLine("""          </div>""")
        }
        embed.footer?.let { appendLine("""          <div class="embed-footer">${escapeHtml(it.text ?: "")}</div>""") }
        appendLine("""        </div>""")
    }

    private fun StringBuilder.appendContainer(container: Container) {
        val borderColor = runCatching { container.accentColor?.let(::hex) }.getOrNull() ?: DEFAULT_ACCENT
        appendLine("""        <div class="cv2-container" style="border-left: 4px solid $borderColor">""")
        for (child in container.components) {
            when (child) {
                is TextDisplay -> appendLine("""          <div class="cv2-text">${markdown.container(child.content)}</div>""")
                is Section -> appendSection(child)
                is Separator -> appendLine(if (child.isDivider) """          <hr class="cv2-divider">""" else """          <div class="cv2-spacer"></div>""")
                is ActionRow -> appendButtons(child.components.filterIsInstance<Button>())
                is MediaGallery -> child.items.forEach {
                    appendLine("""          <div class="cv2-media"><img src="${escapeHtml(it.url)}" alt="media"></div>""")
                }
                else -> {}
            }
        }
        appendLine("""        </div>""")
    }

    private fun StringBuilder.appendSection(section: Section) {
        appendLine("""          <div class="cv2-section">""")
        section.accessory.let { thumbnail ->
            runCatching { thumbnail.javaClass.getMethod("getUrl").invoke(thumbnail) as? String }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { appendLine("""            <img src="${escapeHtml(it)}" alt="thumbnail">""") }
        }
        runCatching {
            @Suppress("UNCHECKED_CAST")
            section.javaClass.getMethod("getComponents").invoke(section) as? List<Any?>
        }.getOrNull()?.filterIsInstance<TextDisplay>()?.firstOrNull()?.let {
            appendLine("""            <div class="cv2-text" style="padding: 0;">${markdown.container(it.content)}</div>""")
        }
        appendLine("""          </div>""")
    }

    private fun StringBuilder.appendButtons(buttons: List<Button>) {
        if (buttons.isEmpty()) return
        appendLine("""          <div class="cv2-buttons">""")
        for (button in buttons) {
            val cssClass = when (button.style.name.lowercase()) {
                "danger" -> "cv2-btn cv2-btn-danger"
                "success" -> "cv2-btn cv2-btn-success"
                "secondary" -> "cv2-btn cv2-btn-secondary"
                else -> "cv2-btn cv2-btn-primary"
            }
            appendLine("""            <span class="$cssClass">${escapeHtml(button.label)}</span>""")
        }
        appendLine("""          </div>""")
    }

    private fun StringBuilder.appendAttachments(message: Message) {
        if (message.attachments.isEmpty()) return
        appendLine("""        <div class="attachments">""")
        for (attachment in message.attachments) {
            val name = escapeHtml(attachment.fileName)
            val isImage = attachment.isImage || attachment.fileName.substringAfterLast('.').lowercase() in IMAGE_EXTENSIONS
            val dataUri = embedAttachment(attachment.url)
            when {
                dataUri == null -> appendLine("""          <a href="${escapeHtml(attachment.url)}" class="attachment" target="_blank">📎 $name</a>""")
                isImage -> appendLine("""          <div class="attachment-image"><img src="$dataUri" alt="$name" loading="lazy" tabindex="0" title="$name"></div>""")
                else -> appendLine("""          <a href="$dataUri" class="attachment" download="$name">📎 $name</a>""")
            }
        }
        appendLine("""        </div>""")
    }

    private fun StringBuilder.appendReactions(message: Message) {
        if (message.reactions.isEmpty()) return
        appendLine("""        <div class="reactions">""")
        for (reaction in message.reactions) {
            appendLine("""          <span class="reaction">${escapeHtml(reaction.emoji.asReactionCode)} ${reaction.count}</span>""")
        }
        appendLine("""        </div>""")
    }

    companion object {
        /** Zeiten in der Systemzeitzone (`time/SystemTime`). */
        private const val TIME_PATTERN = "dd.MM.yyyy HH:mm"
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern(TIME_PATTERN)
        private const val CONTINUATION_MINUTES = 7L
        private const val AVATAR_SIZE = "?size=64"
        private const val DEFAULT_ACCENT = "#5865f2"
        private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "svg")

        private val STYLE = """
    * { margin: 0; padding: 0; box-sizing: border-box; }
    body { background: #313338; color: #dbdee1; font-family: -apple-system, 'Helvetica Neue', Helvetica, Arial, sans-serif; font-size: 15px; }
    .header { background: #2b2d31; padding: 20px 24px; border-bottom: 1px solid #1e1f22; }
    .header h1 { color: #f2f3f5; font-size: 20px; margin-bottom: 8px; }
    .meta { color: #949ba4; font-size: 13px; margin-top: 4px; }
    .stats { color: #949ba4; font-size: 13px; margin-top: 8px; }
    .messages { padding: 16px 0; }
    .message-group { display: flex; gap: 16px; padding: 4px 16px; margin-bottom: 4px; }
    .message-group:hover { background: #2e3035; }
    .message-group.continuation { padding-left: 72px; }
    .avatar { width: 40px; height: 40px; border-radius: 50%; object-fit: cover; flex-shrink: 0; margin-top: 2px; }
    .message-content { flex: 1; min-width: 0; }
    .message-header { display: flex; align-items: baseline; gap: 8px; margin-bottom: 4px; }
    .username { font-weight: 600; font-size: 15px; }
    .bot-badge { background: #5865f2; color: white; font-size: 10px; padding: 1px 4px; border-radius: 3px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.5px; }
    .timestamp { color: #949ba4; font-size: 12px; }
    .message-text { line-height: 1.5; word-break: break-word; white-space: pre-wrap; }
    .message-text a { color: #00a8fc; }
    .mention { background: rgba(88,101,242,.3); color: #c9cdfb; border-radius: 3px; padding: 0 2px; }
    code { background: #1e1f22; padding: 2px 6px; border-radius: 4px; font-family: Consolas, 'Courier New', monospace; font-size: 14px; }
    pre { background: #1e1f22; border-radius: 6px; padding: 12px; margin: 4px 0; overflow-x: auto; }
    pre code { background: none; padding: 0; font-size: 14px; }
    .spoiler { background: #202225; color: transparent; border-radius: 3px; padding: 0 2px; cursor: pointer; }
    .spoiler:hover { color: inherit; background: #40444b; }
    /* Classic embeds */
    .embed { background: #2b2d31; border-radius: 4px; padding: 12px 16px; margin: 4px 0; max-width: 520px; }
    .embed-title { font-weight: 600; font-size: 15px; color: #f2f3f5; margin-bottom: 8px; }
    .embed-description { color: #dbdee1; font-size: 14px; line-height: 1.5; }
    .embed-field { margin-top: 8px; }
    .embed-field .field-name { font-size: 13px; font-weight: 700; color: #f2f3f5; display: block; margin-bottom: 2px; }
    .embed-field .field-value { font-size: 14px; color: #dbdee1; }
    .embed-footer { font-size: 12px; color: #949ba4; margin-top: 8px; border-top: 1px solid #3f4147; padding-top: 8px; }
    /* Components v2 */
    .cv2-container { background: #2b2d31; border-radius: 8px; margin: 6px 0; max-width: 560px; overflow: hidden; }
    .cv2-text { padding: 10px 14px; font-size: 14px; line-height: 1.6; color: #dbdee1; }
    .cv2-text h1, .cv2-text h2, .cv2-text h3 { color: #f2f3f5; font-size: 17px; margin-bottom: 4px; }
    .cv2-text .subtext { font-size: 11px; color: #949ba4; }
    .cv2-divider { border: none; border-top: 1px solid #3f4147; margin: 2px 0; }
    .cv2-spacer { height: 8px; }
    .cv2-buttons { display: flex; flex-wrap: wrap; gap: 8px; padding: 8px 14px; }
    .cv2-btn { display: inline-block; border-radius: 4px; padding: 5px 14px; font-size: 14px; font-weight: 500; }
    .cv2-btn-primary { background: #5865f2; color: white; }
    .cv2-btn-danger { background: #ed4245; color: white; }
    .cv2-btn-secondary { background: #4e5058; color: white; }
    .cv2-btn-success { background: #23a55a; color: white; }
    .cv2-section { display: flex; align-items: flex-start; gap: 12px; padding: 10px 14px; }
    .cv2-section img { width: 56px; height: 56px; border-radius: 4px; object-fit: cover; flex-shrink: 0; }
    .cv2-media img { width: 100%; max-height: 300px; object-fit: cover; display: block; }
    /* Misc */
    .attachments { margin: 4px 0; display: flex; flex-direction: column; gap: 4px; }
    .attachment { color: #00a8fc; text-decoration: none; font-size: 14px; }
    .attachment:hover { text-decoration: underline; }
    .attachment-image { margin: 4px 0; }
    .attachment-image img { max-width: 400px; max-height: 300px; border-radius: 4px; display: block; cursor: zoom-in; border: 1px solid #3f4147; }
    .attachment-image img:focus { max-width: 100%; max-height: none; cursor: zoom-out; outline: none; }
    .reactions { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 4px; }
    .thread-head { margin: 16px 16px 8px; padding: 8px 12px; border-left: 4px solid #f0b232; background: #2b2d31; border-radius: 4px; color: #f2f3f5; font-weight: 600; }
    .reaction { background: #2b2d31; border: 1px solid #3f4147; border-radius: 8px; padding: 2px 6px; font-size: 13px; display: flex; align-items: center; gap: 4px; }""".removePrefix("\n")
    }
}
