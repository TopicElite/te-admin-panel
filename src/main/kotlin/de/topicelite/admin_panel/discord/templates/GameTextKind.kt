package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.discord.templates.Placeholders.GLOBAL
import de.topicelite.admin_panel.discord.templates.Placeholders.REASON
import de.topicelite.admin_panel.discord.templates.Placeholders.of

/**
 * Register of the texts players see in FiveM: the cards of the connect window ([TemplateMedium.GAME_CARD]:
 * upper line = `authorName`, title, text = `description`, footer) and kick reasons
 * ([TemplateMedium.GAME_TEXT]: only `description`). The panel sends them to te_staff; see
 * `docs/discord.md` → "Message templates" (in-game texts).
 *
 * [filledInGame]: te_staff needs the text without asking the panel (connect window, kicks in the game).
 * It fetches these every few minutes from `GET /api/fivem/server/game-texts` with only the global
 * placeholders filled and fills the own ones itself (same rule: an empty placeholder drops its line).
 */
enum class GameTextKind(
    override val group: TemplateGroup,
    override val medium: TemplateMedium,
    override val hinted: Boolean,
    ownPlaceholders: List<TemplatePlaceholder>,
    val filledInGame: Boolean = false,
) : TemplateKind {
    CONNECT_WELCOME(
        TemplateGroup.CONNECT, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
    ),
    CONNECT_NOT_ON_DISCORD(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = false, emptyList(),
    ),
    CONNECT_WHITELIST_UNAVAILABLE(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true, emptyList(),
    ),
    CONNECT_NOT_WHITELISTED(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = false, emptyList(),
    ),
    CONNECT_SECURITY(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true, emptyList(),
        filledInGame = true,
    ),
    CONNECT_UNVERIFIED(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true, emptyList(),
    ),
    CONNECT_BANNED(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = false, REASON,
    ),
    CONNECT_TEMP_BANNED(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = false, REASON + REMAINING,
    ),
    CONNECT_BAN_EVASION(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true,
        REASON + of("original.account", "beispiel_alt") +
            of("remaining", "2 Tage, 3 Stunden", variant = "connect-ban-evasion"),
    ),
    CONNECT_ERROR(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true, emptyList(),
        filledInGame = true,
    ),
    CONNECT_NO_DISCORD_ID(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true, emptyList(),
        filledInGame = true,
    ),
    CONNECT_MAINTENANCE(
        TemplateGroup.CONNECT, TemplateMedium.GAME_CARD, hinted = true,
        MAINTENANCE + QUEUE,
        filledInGame = true,
    ),
    CONNECT_CHECKING(
        TemplateGroup.CONNECT, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
        filledInGame = true,
    ),
    CONNECT_QUEUE(
        TemplateGroup.CONNECT, TemplateMedium.GAME_TEXT, hinted = true, QUEUE,
        filledInGame = true,
    ),
    CONNECT_BUTTON_DISCORD(
        TemplateGroup.CONNECT, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
        filledInGame = true,
    ),
    CONNECT_BUTTON_UNBAN(
        TemplateGroup.CONNECT, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
        filledInGame = true,
    ),
    KICK_BAN(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = true, REASON,
    ),
    KICK_TEMP_BAN(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = false,
        REASON + of("until", "31.12.2026 18:00 (UTC)", variant = "kick") + REMAINING,
    ),
    KICK_BAN_RESTORED(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = true,
        of("action.id", "7"),
    ),
    KICK_LICENSE_CHANGE(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
    ),
    KICK_MAINTENANCE(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = true,
        MAINTENANCE,
    ),
    KICK_STAFF(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = true,
        REASON + of("staff.name", "beispiel_admin", variant = "kick-staff"),
        filledInGame = true,
    ),
    KICK_SECURITY(
        TemplateGroup.KICKS, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
        filledInGame = true,
    ),
    /** Title of the in-game message after a warn from the staff menu; the reason is the message under it. */
    INGAME_WARNED(
        TemplateGroup.IN_GAME, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
    ),
    INGAME_WARNED_VERBAL(
        TemplateGroup.IN_GAME, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
    ),
    /** Title of the in-game message after a ban from the staff menu. */
    INGAME_BANNED(
        TemplateGroup.IN_GAME, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
    ),
    /** Message to the players a /report captured (switch "notify captured players" of the ticket configuration). */
    REPORT_CAPTURED(
        TemplateGroup.IN_GAME, TemplateMedium.GAME_TEXT, hinted = true, emptyList(),
    ),
    ;

    override val placeholders: List<TemplatePlaceholder> = GLOBAL + ownPlaceholders

    /** Game texts have no color, images or timestamp; a card has no timestamp either. */
    override val style: MessageTemplate
        get() = if (medium == TemplateMedium.GAME_CARD) MessageTemplate(footerTimestamp = false) else MessageTemplate()
}

private val REMAINING = of("remaining", "2 Tage, 3 Stunden", variant = "ban")

private val MAINTENANCE = of("maintenance.title", "Server-Wartung") +
    of("maintenance.message", "Wir sind gleich zurück.")

private val QUEUE = of("queue.position", "3") +
    of("queue.size", "12")
