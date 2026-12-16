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
 * Ein Changelog-Eintrag. Wird über `/changelog` (Admin) gepflegt und allen WebUsern angezeigt;
 * ein neuer Eintrag (höhere `id`) löst bei jedem WebUser einmalig das „Neue Änderungen"-Popup aus.
 *
 * **Erstellen = sofort live** — kein Draft-Status. Das Popup hängt an der monoton steigenden `id`
 * (vs. `WebUser.lastSeenChangelogId`), das Bearbeiten eines bestehenden Eintrags feuert es also nicht.
 * `authorName` ist bewusst ein String (kein FK) — er soll ein späteres Löschen des Autors überleben.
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
