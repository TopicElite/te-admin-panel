package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedButtonDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedImageItemDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import de.topicelite.admin_panel.utils.HexColor
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.buttons.ButtonStyle
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.mediagallery.MediaGallery
import net.dv8tion.jda.api.components.mediagallery.MediaGalleryItem
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.thumbnail.Thumbnail
import java.awt.Color

/**
 * Builder-Payload ↔ Components V2, in beide Richtungen. [read] ist streng: `null` bei allem, was
 * [build] nicht erzeugen kann — lieber „nicht bearbeitbar" als beim Speichern still etwas verlieren.
 */
internal object EmbedPayloadComponents {
    private val DEFAULT_COLOR = Color(0x5865F2)

    fun parseColor(hex: String): Color = try {
        Color.decode(hex)
    } catch (_: Exception) {
        DEFAULT_COLOR
    }

    fun build(payload: EmbedPayloadDto): List<ContainerChildComponent> = payload.components.mapNotNull { component ->
        when (component.type) {
            "text" -> component.content?.takeIf { it.isNotBlank() }?.let { TextDisplay.of(it) }
            "separator" -> separator(component)
            "image" -> gallery(component)
            "section" -> section(component)
            "buttons" -> linkButtons(component)
            else -> null
        }
    }

    private fun separator(component: EmbedComponentDto): Separator {
        val spacing = if (component.spacing == "LARGE") Separator.Spacing.LARGE else Separator.Spacing.SMALL
        return if (component.divider != false) Separator.createDivider(spacing) else Separator.createInvisible(spacing)
    }

    private fun gallery(component: EmbedComponentDto): MediaGallery? {
        val items = component.imageItems
            ?.filter { it.url.isNotBlank() }
            ?.map { MediaGalleryItem.fromUrl(it.url) }
        return if (!items.isNullOrEmpty()) MediaGallery.of(items) else null
    }

    private fun section(component: EmbedComponentDto): ContainerChildComponent? {
        val text = component.content?.takeIf { it.isNotBlank() } ?: return null
        val thumb = component.thumbnailUrl?.takeIf { it.isNotBlank() }
        return if (thumb != null) Section.of(Thumbnail.fromUrl(thumb), TextDisplay.of(text)) else TextDisplay.of(text)
    }

    private fun linkButtons(component: EmbedComponentDto): ActionRow? {
        val buttons = component.buttons.orEmpty()
            .filter { it.label.isNotBlank() && it.url.isNotBlank() }
            .map { Button.link(it.url, it.label) }
        return if (buttons.isNotEmpty()) ActionRow.of(buttons) else null
    }

    /** Ein V2-Container → Builder-Payload, `null` bei Unbekanntem. */
    fun read(container: Container): EmbedPayloadDto? {
        if (container.isSpoiler) return null
        val blocks = container.components.map { child -> readChild(child) ?: return null }
        if (blocks.isEmpty()) return null
        val color = container.accentColorRaw?.let(HexColor::of) ?: EmbedBuilderService.DEFAULT_ACCENT
        return EmbedPayloadDto(accentColor = color, components = blocks)
    }

    private fun readChild(child: ContainerChildComponent): EmbedComponentDto? = when (child) {
        is TextDisplay -> EmbedComponentDto(type = "text", content = child.content)
        is Separator -> EmbedComponentDto(
            type = "separator",
            spacing = if (child.spacing == Separator.Spacing.LARGE) "LARGE" else "SMALL",
            divider = child.isDivider,
        )
        is MediaGallery -> readGallery(child)
        is Section -> readSection(child)
        is ActionRow -> readLinkButtons(child)
        else -> null
    }

    private fun readGallery(gallery: MediaGallery): EmbedComponentDto? {
        val items = gallery.items
        if (items.isEmpty() || items.any { it.isSpoiler || !it.description.isNullOrBlank() }) return null
        return EmbedComponentDto(type = "image", imageItems = items.map { EmbedImageItemDto(it.url) })
    }

    /** Der Builder kennt nur Thumbnail + genau einen Text; ein Button als Accessory (Ticket-Stil) passt nicht. */
    private fun readSection(section: Section): EmbedComponentDto? {
        val thumb = section.accessory as? Thumbnail ?: return null
        if (thumb.isSpoiler || !thumb.description.isNullOrBlank()) return null
        val text = section.contentComponents.singleOrNull() as? TextDisplay ?: return null
        return EmbedComponentDto(type = "section", content = text.content, thumbnailUrl = thumb.url)
    }

    /** Nur Link-Buttons ohne Emoji; Custom-ID-Buttons (Ticket-Panel) oder Selects passen nicht. */
    private fun readLinkButtons(row: ActionRow): EmbedComponentDto? {
        val buttons = row.components.map { component ->
            val button = component as? Button ?: return null
            val url = button.url
            if (button.style != ButtonStyle.LINK || url.isNullOrBlank() || button.label.isNullOrBlank()
                || button.emoji != null || button.isDisabled
            ) return null
            EmbedButtonDto(label = button.label, url = url)
        }
        if (buttons.isEmpty()) return null
        return EmbedComponentDto(type = "buttons", buttons = buttons)
    }
}
