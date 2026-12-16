package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.entities.Message

/** Ephemere Antworten der Ticket-Befehle, -Knöpfe und -Modals, die an mehreren Stellen vorkommen. */
internal object TicketReplies {
    private const val INPUT_ECHO_MAX = 1500
    private val CHANNEL_NAME_FORBIDDEN = Regex("[^a-z0-9äöüß-]")

    fun categoryNotFound(bot: BotTexts, categoryId: Long) = bot.get("bot.tickets.category-not-found", categoryId.toString())

    /** Hängt den Hinweis an, wenn Discords Umbenennungs-Grenze die Umbenennung verzögert. */
    fun withRenameNotice(bot: BotTexts, text: String, delaySec: Long?): String =
        if (delaySec == null) text else bot.get("bot.tickets.rename-notice", text, delaySec.toString())

    /** „X wurde hinzugefügt.“ / „X, Y wurden entfernt.“ ([added]) plus die übersprungenen Einträge. */
    fun resultText(bot: BotTexts, done: List<String>, skipped: List<String>, added: Boolean): String = buildString {
        if (done.isNotEmpty()) append(bot.get(if (added) "bot.tickets.result.added" else "bot.tickets.result.removed", done.joinToString(", "), done.size))
        if (skipped.isNotEmpty()) {
            if (isNotEmpty()) append('\n')
            append(bot.get("bot.tickets.result.not-found", skipped.joinToString(", ")))
        }
    }.take(Message.MAX_CONTENT_LENGTH)

    /** Fehlermeldung mit dem getippten Text zum Kopieren — sonst wäre die Begründung weg. */
    fun withInput(bot: BotTexts, message: String, input: String): String =
        bot.get("bot.tickets.with-input", message, TicketModalForm.shorten(input.replace("```", "'''"), INPUT_ECHO_MAX))

    /** Kanalname aus der Eingabe von `/ticket rename`: Kleinbuchstaben, Ziffern, Bindestriche. */
    fun channelName(input: String): String =
        input.lowercase()
            .replace(' ', '-')
            .replace(CHANNEL_NAME_FORBIDDEN, "")
            .take(TicketCommandModals.CHANNEL_NAME_MAX)
}
