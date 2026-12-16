package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import org.hibernate.Length

/**
 * Gestaltung einer Components-V2-Nachricht (Begrüßung, Verifizierung, Rollenvergabe):
 * eine Textzeile über dem Kasten ([content]) und darunter ein Container mit Akzentfarbe,
 * Titel, Beschreibung, Thumbnail, Banner und Fußzeile. Platzhalter (`{user}` …) sind in allen
 * Textfeldern und in den Bild-URLs erlaubt — siehe `DiscordPlaceholderService`.
 *
 * Wird je Entity höchstens **einmal** eingebettet; die Spalten heißen daher ohne Präfix
 * (`content`, `title`, …). Bauen tut die Nachricht `DiscordCommunityMessageBuilder`.
 */
@Embeddable
class DiscordMessageDesign(
    /** Zeile über dem Kasten — z. B. die Begrüßung mit Erwähnung. */
    @Column(length = Length.LONG32)
    var content: String = "",

    @Column(length = 256)
    var title: String = "",

    @Column(length = Length.LONG32)
    var description: String = "",

    /** Kleines Bild rechts neben Titel/Beschreibung; `{user_avatar}` erlaubt. */
    @Column(length = 1024)
    var thumbnailUrl: String = "",

    /** Banner unter der Beschreibung. */
    @Column(length = 1024)
    var imageUrl: String = "",

    @Column(length = 512)
    var footerText: String = "",

    @Column(length = 7)
    var accentColor: String = DEFAULT_ACCENT,

    /** false = alle Teile ohne Container (ohne Farbleiste) direkt untereinander. */
    var showContainer: Boolean = true,
) {

    /** Übernimmt alle Felder aus [other] (für Speichern auf die verwaltete Entity). */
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
     * Kürzt alle Texte auf die Spaltenlängen bzw. das Discord-Limit und bringt die Farbe in die
     * Form `#RRGGBB` (ungültig → Discord-Blau). Rufen die Config-Services vor dem Speichern auf.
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
        /** Discord erlaubt 4000 Zeichen Text je Components-V2-Nachricht. */
        const val MAX_TEXT = 4000

        private val HEX = Regex("^#?([0-9a-fA-F]{6})$")

        /** `#rrggbb`/`rrggbb` → `#RRGGBB`, alles andere → [DEFAULT_ACCENT]. */
        fun normalizeColor(raw: String?): String {
            val match = HEX.matchEntire(raw?.trim() ?: "") ?: return DEFAULT_ACCENT
            return "#" + match.groupValues[1].uppercase()
        }
    }
}
