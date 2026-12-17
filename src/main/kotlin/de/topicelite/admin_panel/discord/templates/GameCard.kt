package de.topicelite.admin_panel.discord.templates

/** Texts te_staff fills itself, see [DiscordTemplateService.gameTextsForStaff]. */
data class GameTextBundle(val cards: Map<String, GameCard>, val texts: Map<String, String>)

/**
 * A card of the FiveM connect window, filled from a [GameTextKind]. te_staff gets it as `card` in the
 * connect answer; [plainText] is the same as one text for `setKickReason`, where no card is drawn.
 */
data class GameCard(val upperLine: String, val title: String, val text: String, val footer: String) {

    fun plainText(): String = listOf(listOf(upperLine, title).filter { it.isNotBlank() }.joinToString("\n"), text, footer)
        .filter { it.isNotBlank() }
        .joinToString("\n\n")

    companion object {
        fun of(message: RenderedMessage) = GameCard(message.author, message.title, message.description, message.footerText)
    }
}
