package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import org.hibernate.Length

/**
 * Design of a Components V2 message (welcome, verification, role panel): a text line above the box ([content]) and
 * below it a container with accent color, title, description, thumbnail, banner and footer. Placeholders (`{user}`
 * …) are allowed in all text fields and image URLs, see `DiscordPlaceholderService`.
 *
 * Embedded at most **once** per entity, so the columns carry no prefix (`content`, `title`, …).
 * `DiscordCommunityMessageBuilder` builds the message.
 */
@Embeddable
class DiscordMessageDesign(
    /** Line above the box, e.g. the welcome with a mention. */
    @Column(length = Length.LONG32)
    var content: String = "",

    @Column(length = 256)
    var title: String = "",

    @Column(length = Length.LONG32)
    var description: String = "",

    /** Small image beside title and description; `{user_avatar}` allowed. */
    @Column(length = 1024)
    var thumbnailUrl: String = "",

    /** Banner below the description. */
    @Column(length = 1024)
    var imageUrl: String = "",

    @Column(length = 512)
    var footerText: String = "",

    @Column(length = 7)
    var accentColor: String = DEFAULT_ACCENT,

    /** false = all parts stacked without a container (no color bar). */
    var showContainer: Boolean = true,
) {

    /** Copies all fields from [other] (to save onto the managed entity). */
    fun copyFrom(other: DiscordMessageDesign) {
        if (other === this) return
        content = other.content
        title = other.title
        description = other.description
        thumbnailUrl = other.thumbnailUrl
        imageUrl = other.imageUrl
        footerText = other.footerText
        accentColor = other.accentColor
        showContainer = other.showContainer
    }

    /**
     * Truncates all texts to the column lengths or the Discord limit and normalizes the color to `#RRGGBB` (invalid
     * → Discord blurple). The config services call it before saving.
     */
    fun normalize() {
        content = content.trim().take(MAX_TEXT)
        title = title.trim().take(MAX_TITLE)
        description = description.trim().take(MAX_TEXT)
        thumbnailUrl = thumbnailUrl.trim().take(MAX_URL)
        imageUrl = imageUrl.trim().take(MAX_URL)
        footerText = footerText.trim().take(MAX_FOOTER)
        accentColor = normalizeColor(accentColor)
    }

    companion object {
        const val DEFAULT_ACCENT = "#5865F2"
        const val MAX_TITLE = 256
        const val MAX_URL = 1024
        const val MAX_FOOTER = 512
        /** Discord allows 4000 characters of text per Components V2 message. */
        const val MAX_TEXT = 4000

        private val HEX = Regex("^#?([0-9a-fA-F]{6})$")

        /** `#rrggbb`/`rrggbb` → `#RRGGBB`, anything else → [DEFAULT_ACCENT]. */
        fun normalizeColor(raw: String?): String {
            val match = HEX.matchEntire(raw?.trim() ?: "") ?: return DEFAULT_ACCENT
            return "#" + match.groupValues[1].uppercase()
        }
    }
}
