package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

/**
 * A release whose notes the panel has already handled: either a [Changelog] entry was created for it or it was
 * deliberately skipped (first start of the feature). Stays when the entry is deleted, so an entry the operator
 * removed is never created again.
 */
@Entity
@Table(name = "changelog_release_import")
class ChangelogReleaseImport(
    @Id
    @Column(length = 64)
    var releaseVersion: String = "",
    var importedAt: LocalDateTime = utcNow(),
)
