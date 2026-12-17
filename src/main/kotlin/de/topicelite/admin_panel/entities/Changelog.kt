package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ChangelogCategory
import de.topicelite.admin_panel.i18n.PanelLanguage
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.MapKeyColumn
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * A changelog entry, maintained via `/changelog` (admin) and shown to all web users; a new entry (higher
 * `id`) triggers the "new changes" popup once per web user.
 *
 * **Creating = live immediately**, no draft state. The popup depends on the monotonically increasing `id`
 * (vs. `WebUser.lastSeenChangelogId`), so editing an existing entry does not trigger it. `authorName` is
 * deliberately a String (no FK) so it survives a later deletion of the author.
 *
 * `title`/`body` are the base text, English for release notes, and the fallback for every reader;
 * [translations] (language tag → text) hold further languages. Entries written by hand usually have none.
 */
@Entity
data class Changelog(
    var title: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var category: ChangelogCategory = ChangelogCategory.PANEL,
    var version: String = "",
    @Column(length = Length.LONG32)
    var body: String = "",
    var authorName: String = "",
    var createdAt: LocalDateTime = utcNow(),
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "changelog_translation", joinColumns = [JoinColumn(name = "changelog_id")])
    @MapKeyColumn(name = "language", length = 10)
    var translations: MutableMap<String, ChangelogText> = mutableMapOf(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** The text a reader in [language] sees: the translation into it, otherwise the base text. */
    fun textFor(language: PanelLanguage): ChangelogText = translations[language.tag] ?: ChangelogText(title, body)

    /**
     * Saves an edit made in [language]: into the translation the reader saw, otherwise into the base text.
     * Other languages stay as they are.
     */
    fun edit(language: PanelLanguage, title: String, body: String) {
        if (translations.containsKey(language.tag)) {
            translations[language.tag] = ChangelogText(title, body)
        } else {
            this.title = title
            this.body = body
        }
    }
}

/** Title and body of a changelog entry in one language. */
@Embeddable
data class ChangelogText(
    @Column(nullable = false)
    var title: String = "",
    @Column(nullable = false, length = Length.LONG32)
    var body: String = "",
)
