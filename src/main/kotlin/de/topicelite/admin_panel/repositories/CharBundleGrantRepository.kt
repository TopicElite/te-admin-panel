package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CharBundleGrant
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface CharBundleGrantRepository : JpaRepository<CharBundleGrant, Long> {
    /** Granted bundles on the character page, newest first. */
    fun findTop50ByIdentifierOrderByCreatedAtDesc(identifier: String): List<CharBundleGrant>
}
