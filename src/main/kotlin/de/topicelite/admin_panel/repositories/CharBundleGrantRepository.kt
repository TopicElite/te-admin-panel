package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CharBundleGrant
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface CharBundleGrantRepository : JpaRepository<CharBundleGrant, Long> {
    /** „Vergebene Bundles" auf der Charakter-Detailseite — neueste zuerst. */
    fun findTop50ByIdentifierOrderByCreatedAtDesc(identifier: String): List<CharBundleGrant>
}
