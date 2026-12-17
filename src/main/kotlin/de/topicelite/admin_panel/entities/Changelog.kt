package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ChangelogCategory
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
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
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
