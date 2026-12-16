package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.DiscordMessageDesign
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.i18n.UiMessage
import net.dv8tion.jda.api.components.MessageTopLevelComponent
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.mediagallery.MediaGallery
import net.dv8tion.jda.api.components.mediagallery.MediaGalleryItem
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.thumbnail.Thumbnail
import net.dv8tion.jda.api.entities.emoji.Emoji
import org.springframework.stereotype.Component

/** Ein Button der Community-Nachricht (Verifizieren oder Rollen-Button). */
data class CommunityButtonSpec(
    val customId: String,
    val label: String,
    val emoji: String,
    val style: DiscordButtonStyle,
)

/**
 * Baut aus einem [DiscordMessageDesign] die Components-V2-Nachricht für Begrüßung, Verifizierung
 * und Rollen-Panels. ⚠️ Die Admin-Vorschau (`static/js/discord-preview.js`) bildet genau dieses
 * Layout nach — Änderungen dort mitziehen.
 */
@Component
class DiscordCommunityMessageBuilder(
    private val placeholderService: DiscordPlaceholderService,
) {

    fun build(
        design: DiscordMessageDesign,
        ctx: PlaceholderContext,
        buttons: List<CommunityButtonSpec>,
    ): List<MessageTopLevelComponent> {
        val content = placeholderService.apply(design.content, ctx).trim()
        val title = placeholderService.apply(design.title, ctx).trim()
        val description = placeholderService.apply(design.description, ctx).trim()
        val footer = placeholderService.apply(design.footerText, ctx).trim()
        // Ungültige URLs (z. B. leerer Avatar im Server-Kontext) lässt Discord die ganze Nachricht
        // ablehnen — deshalb nur http(s) durchlassen und den Rest still weglassen.
        val thumbnailUrl = placeholderService.apply(design.thumbnailUrl, ctx).trim().takeIf { isHttpUrl(it) }
        val imageUrl = placeholderService.apply(design.imageUrl, ctx).trim().takeIf { isHttpUrl(it) }

        val children = mutableListOf<ContainerChildComponent>()

        val headText = buildString {
            if (title.isNotBlank()) append("## ").append(title)
            if (description.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(description)
            }
        }
        if (headText.isNotBlank()) {
            if (thumbnailUrl != null) {
                children.add(Section.of(Thumbnail.fromUrl(thumbnailUrl), TextDisplay.of(headText)))
            } else {
                children.add(TextDisplay.of(headText))
            }
        }

        if (imageUrl != null) {
            children.add(MediaGallery.of(MediaGalleryItem.fromUrl(imageUrl)))
        }

        if (buttons.isNotEmpty()) {
            if (children.isNotEmpty()) children.add(Separator.createDivider(Separator.Spacing.SMALL))
            buttons.map { toJdaButton(it) }.chunked(BUTTONS_PER_ROW).forEach { children.add(ActionRow.of(it)) }
        }

        if (footer.isNotBlank()) {
            if (children.isNotEmpty()) children.add(Separator.createDivider(Separator.Spacing.SMALL))
            children.add(TextDisplay.of("-# $footer"))
        }

        val result = mutableListOf<MessageTopLevelComponent>()
        if (content.isNotBlank()) result.add(TextDisplay.of(content))
        if (children.isNotEmpty()) {
            if (design.showContainer) {
                result.add(Container.of(children).withAccentColor(parseColor(design.accentColor) ?: DEFAULT_ACCENT))
            } else {
                // Alle hier verwendeten Bausteine sind auch auf oberster Ebene erlaubt.
                result.addAll(children.filterIsInstance<MessageTopLevelComponent>())
            }
        }
        return result
    }

    /**
     * Prüft ein Design vor dem Speichern/Senden. Liefert Fehlermeldungen fürs Panel,
     * leere Liste = in Ordnung. Platzhalter werden nicht aufgelöst — die Grenzen gelten
     * für den Rohtext (Platzhalter verlängern ihn nur geringfügig).
     */
    fun validate(design: DiscordMessageDesign, buttonCount: Int): List<UiMessage> {
        val errors = mutableListOf<UiMessage>()

        val hasText = listOf(design.content, design.title, design.description, design.footerText).any { it.isNotBlank() }
        if (!hasText && design.imageUrl.isBlank() && buttonCount == 0) {
            errors += UiMessage("discord-admin.design.error.empty")
        }

        val textLength = design.content.length + design.title.length + design.description.length + design.footerText.length
        if (textLength > MAX_TEXT_CHARS) {
            errors += UiMessage("discord-admin.design.error.too-long", textLength, MAX_TEXT_CHARS)
        }

        val components = countComponents(design, buttonCount)
        if (components > MAX_COMPONENTS) {
            errors += UiMessage("discord-admin.design.error.components", components, MAX_COMPONENTS)
        }

        if (!isAllowedUrl(design.thumbnailUrl)) {
            errors += UiMessage("discord-admin.design.error.thumbnail")
        }
        if (!isAllowedUrl(design.imageUrl)) {
            errors += UiMessage("discord-admin.design.error.banner")
        }

        if (parseColor(design.accentColor) == null) {
            errors += UiMessage("discord-admin.design.error.color", design.accentColor)
        }
        return errors
    }

    /** Zählt die Bausteine so, wie Discord sie zählt (verschachtelte inklusive). */
    private fun countComponents(design: DiscordMessageDesign, buttonCount: Int): Int {
        var count = 0
        if (design.content.isNotBlank()) count++
        var inner = 0
        if (design.title.isNotBlank() || design.description.isNotBlank()) {
            inner += if (design.thumbnailUrl.isNotBlank()) 3 else 1 // Section + Thumbnail + Text
        }
        if (design.imageUrl.isNotBlank()) inner++
        if (buttonCount > 0) {
            inner += 1 + buttonCount + (buttonCount + BUTTONS_PER_ROW - 1) / BUTTONS_PER_ROW
        }
        if (design.footerText.isNotBlank()) inner += 2
        if (inner > 0 && design.showContainer) inner++
        return count + inner
    }

    /**
     * Buttons als einfache Reihen (je 5) für ephemere Antworten ohne Components V2 — z. B. die
     * Ausweich-Nachrichten der Dialog-Modi („Als Buttons anzeigen“, Regeln ohne Fenster).
     */
    fun buttonRows(buttons: List<CommunityButtonSpec>): List<ActionRow> =
        buttons.map { toJdaButton(it) }.chunked(BUTTONS_PER_ROW).map { ActionRow.of(it) }

    private fun toJdaButton(spec: CommunityButtonSpec): Button {
        val emoji = spec.emoji.trim().takeIf { it.isNotEmpty() }
            ?.let { runCatching { Emoji.fromFormatted(it) }.getOrNull() }
        val label = spec.label.trim().take(MAX_BUTTON_LABEL).ifBlank { null }
        // Discord verlangt Beschriftung oder Emoji — notfalls ein neutraler Punkt.
        return Button.of(spec.style.toJda(), spec.customId, label ?: if (emoji == null) "•" else null, emoji)
    }

    companion object {
        const val MAX_TEXT_CHARS = 4000
        const val MAX_COMPONENTS = 40
        const val BUTTONS_PER_ROW = 5
        const val MAX_BUTTON_LABEL = 80
        const val DEFAULT_ACCENT = 0x5865F2
        private const val AVATAR_TOKEN = "{user_avatar}"
        private val COLOR_REGEX = Regex("^#[0-9a-fA-F]{6}$")

        /** `#RRGGBB` → Int, sonst `null`. */
        fun parseColor(hex: String?): Int? {
            val value = hex?.trim() ?: return null
            if (!COLOR_REGEX.matches(value)) return null
            return value.substring(1).toInt(16)
        }

        fun isHttpUrl(url: String): Boolean =
            url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

        /** Erlaubt: leer, http(s) oder der Avatar-Platzhalter. */
        fun isAllowedUrl(url: String): Boolean {
            val value = url.trim()
            return value.isEmpty() || value == AVATAR_TOKEN || isHttpUrl(value)
        }
    }
}
