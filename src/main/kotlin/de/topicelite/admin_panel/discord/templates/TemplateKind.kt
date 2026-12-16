package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.Translatable

/** Where a template is shown, and so which of its fields count. Name on screen: `template.medium.<name>`. */
enum class TemplateMedium : Translatable {
    /** Components V2 message (or a classic embed for Twitch): every field. */
    DISCORD,

    /** Card in the connect window of FiveM: upper line, title, text, footer. */
    GAME_CARD,

    /** One line of text in the game, e.g. a kick reason: only the text. */
    GAME_TEXT,
    ;

    override val labelKey: String get() = "template.medium." + name.lowercase().replace('_', '-')
}

/** Sections of the template list. Name on screen: `template.group.<name>`. */
enum class TemplateGroup : Translatable {
    CHANGELOG_DEPLOY,
    OPERATIONS,
    SANCTIONS,
    PLAYER_NOTICES,
    SECURITY,
    SUPPORT,
    TICKET_FLOW,
    INTEGRATIONS,
    FACTIONS,
    CONNECT,
    KICKS,
    IN_GAME,
    ;

    override val labelKey: String get() = "template.group." + name.lowercase().replace('_', '-')
}

/**
 * A text the panel sends whose look an operator can change: one entry of [DiscordMessageKind] or
 * [GameTextKind]. [name] is the key in `discord_message_template.kind` and must be unique across both
 * registers; renaming an entry drops its stored template. Docs: `docs/discord.md`.
 *
 * Name and hint on the settings page are messages: [labelKey] (`template.kind.<slug>`) and, where
 * [hinted], [hintKey]. The default contents are what Discord and the game show: one per language ([defaults]),
 * texts from [TemplateTexts], look (color, images, timestamp) from [style] for every language.
 */
sealed interface TemplateKind : Translatable {
    val name: String
    val group: TemplateGroup
    val hinted: Boolean
    val medium: TemplateMedium
    /** Color, images and timestamp of the default; its texts are empty. */
    val style: MessageTemplate

    /** Global placeholders first, then those of this kind. */
    val placeholders: List<TemplatePlaceholder>

    val placeholderNames: Set<String> get() = placeholders.map { it.name }.toSet()

    val slug: String get() = name.lowercase().replace('_', '-')

    override val labelKey: String get() = "template.kind.$slug"

    /** The neutral default in [language]. */
    fun defaults(language: PanelLanguage): MessageTemplate = TemplateTexts.defaults(this, language)

    /** The hint below the name, `null` without one. */
    val hintKey: String? get() = if (hinted) "$labelKey.hint" else null
}

/** Look of a default in the registers: [MessageTemplate] without texts. */
internal fun look(color: String, thumbnailUrl: String = "", imageUrl: String = "", footerTimestamp: Boolean = true) =
    MessageTemplate(color = color, thumbnailUrl = thumbnailUrl, imageUrl = imageUrl, footerTimestamp = footerTimestamp)

object TemplateKinds {
    val all: List<TemplateKind> by lazy { DiscordMessageKind.entries + GameTextKind.entries }

    fun fromSlug(slug: String): TemplateKind? = all.firstOrNull { it.slug == slug }

    fun fromName(name: String): TemplateKind? = all.firstOrNull { it.name == name }
}
