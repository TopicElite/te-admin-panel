package de.topicelite.admin_panel.discord.templates

import net.dv8tion.jda.api.EmbedBuilder
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.mediagallery.MediaGallery
import net.dv8tion.jda.api.components.mediagallery.MediaGalleryItem
import net.dv8tion.jda.api.components.section.Section
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.thumbnail.Thumbnail
import net.dv8tion.jda.api.entities.MessageEmbed
import java.awt.Color

/**
 * [RenderedMessage] → Components V2 container. Order: headline (with the thumbnail beside it),
 * image, what the sender adds ([extras]: lists, buttons), footer. `static/js/discord-preview.js`
 * draws the same order.
 */
object TemplateComponents {

    fun container(message: RenderedMessage, extras: List<ContainerChildComponent> = emptyList()): Container {
        val children = mutableListOf<ContainerChildComponent>()
        val headline = message.headline()
        when {
            headline.isBlank() -> Unit
            message.thumbnailUrl != null -> children += Section.of(Thumbnail.fromUrl(message.thumbnailUrl), TextDisplay.of(headline))
            else -> children += TextDisplay.of(headline)
        }
        message.imageUrl?.let { children += MediaGallery.of(MediaGalleryItem.fromUrl(it)) }
        children += extras
        if (message.footer.isNotBlank()) {
            children += Separator.createDivider(Separator.Spacing.SMALL)
            children += TextDisplay.of(message.footer.lines().joinToString("\n") { "-# $it" })
        }
        return Container.of(children).withAccentColor(Color(message.color))
    }

    /** Classic embed for posts that are edited as embeds (Twitch); title and author link to [url]. */
    fun embed(message: RenderedMessage, url: String? = null): MessageEmbed {
        val builder = EmbedBuilder().setColor(Color(message.color))
        if (message.author.isNotBlank()) builder.setAuthor(message.author.take(MessageEmbed.AUTHOR_MAX_LENGTH), url, message.thumbnailUrl)
        if (message.title.isNotBlank()) builder.setTitle(message.title.take(MessageEmbed.TITLE_MAX_LENGTH), url)
        if (message.description.isNotBlank()) builder.setDescription(message.description)
        message.thumbnailUrl?.let(builder::setThumbnail)
        message.imageUrl?.let(builder::setImage)
        if (message.footerText.isNotBlank()) builder.setFooter(message.footerText.take(MessageEmbed.TEXT_MAX_LENGTH))
        message.timestamp?.let(builder::setTimestamp)
        return builder.build()
    }
}
