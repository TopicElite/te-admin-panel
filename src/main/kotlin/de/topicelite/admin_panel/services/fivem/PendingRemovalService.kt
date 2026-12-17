package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.PendingRemoval
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.repositories.PendingRemovalRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Deletions in the draft/deploy workflow ([PendingRemoval]). Without them nothing would be in TESTING after a
 * delete, and "Publish" would refuse the deploy request although the dev server already has the deletion.
 *
 * Deliberately no "never generated" distinction: a changed, already published entry is in DRAFT too. In doubt a
 * deploy request is created that changes nothing.
 */
@Service
class PendingRemovalService(
    private val repo: PendingRemovalRepository,
) {
    /** On delete: from now on the entry is missing on the dev server only after the next generation. */
    @Transactional
    fun record(scope: RemovalScope, entryKey: String) {
        repo.save(PendingRemoval(scope = scope, entryKey = entryKey))
    }

    /** Recreated with the same key: the new entry goes through the workflow itself. */
    @Transactional
    fun forget(scope: RemovalScope, entryKey: String) {
        repo.deleteAll(repo.findAllByScopeAndEntryKey(scope, entryKey))
    }

    fun testing(scope: RemovalScope): List<PendingRemoval> =
        repo.findAllByScopeInAndPublishState(setOf(scope), PublishState.TESTING).sortedBy { it.entryKey }

    /** After "Generate on dev": DRAFT → TESTING. */
    @Transactional
    fun markTesting(scopes: Set<RemovalScope>): Int = promote(scopes, PublishState.DRAFT, PublishState.TESTING)

    /** On publish: TESTING → REVIEW. Counts like a published entry. */
    @Transactional
    fun publish(scope: RemovalScope): Int = promote(setOf(scope), PublishState.TESTING, PublishState.REVIEW)

    /** After the transfer to live the deletion is live; the placeholder is no longer needed. */
    @Transactional
    fun clearPublished(scopes: Set<RemovalScope>): Int {
        val done = repo.findAllByScopeInAndPublishState(scopes, PublishState.REVIEW)
        repo.deleteAll(done)
        return done.size
    }

    private fun promote(scopes: Set<RemovalScope>, from: PublishState, to: PublishState): Int {
        val found = repo.findAllByScopeInAndPublishState(scopes, from)
        found.forEach { it.publishState = to }
        repo.saveAll(found)
        return found.size
    }
}
