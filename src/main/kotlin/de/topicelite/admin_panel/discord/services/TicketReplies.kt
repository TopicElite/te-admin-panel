package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.entities.Message

/** Ephemeral replies of the ticket commands, buttons and modals that occur in several places. */
internal object TicketReplies {
    private const val INPUT_ECHO_MAX = 1500
    private val CHANNEL_NAME_FORBIDDEN = Regex("[^a-z0-9äöüß-]")

    fun categoryNotFound(bot: BotTexts, categoryId: Long) = bot.get("bot.tickets.category-not-found", categoryId.toString())

    /** Appends the hint when Discord's rename limit delays the rename. */
    fun withRenameNotice(bot: BotTexts, text: String, delaySec: Long?): String =
        if (delaySec == null) text else bot.get("bot.tickets.rename-notice", text, delaySec.toString())

    /** "X was added." / "X, Y were removed." ([added]) plus the skipped entries. */
    fun resultText(bot: BotTexts, done: List<String>, skipped: List<String>, added: Boolean): String = buildString {
        if (done.isNotEmpty()) append(bot.get(if (added) "bot.tickets.result.added" else "bot.tickets.result.removed", done.joinToString(", "), done.size))
        if (skipped.isNotEmpty()) {
            if (isNotEmpty()) append('\n')
            append(bot.get("bot.tickets.result.not-found", skipped.joinToString(", ")))
        }
    }.take(Message.MAX_CONTENT_LENGTH)

    /** Error message with the typed text for copying; otherwise the reasoning would be lost. */
    fun withInput(bot: BotTexts, message: String, input: String): String =
        bot.get("bot.tickets.with-input", message, TicketModalForm.shorten(input.replace("```", "'''"), INPUT_ECHO_MAX))

    /** Channel name from the `/ticket rename` input: lowercase letters, digits, hyphens. */
    fun channelName(input: String): String =
        input.lowercase()
            .replace(' ', '-')
            .replace(CHANNEL_NAME_FORBIDDEN, "")
            .take(TicketCommandModals.CHANNEL_NAME_MAX)
}
