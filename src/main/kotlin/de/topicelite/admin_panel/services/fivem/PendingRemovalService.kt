package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.PendingRemoval
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.repositories.PendingRemovalRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Löschungen im Entwurf-/Deploy-Workflow ([PendingRemoval]). Ohne sie bliebe nach dem Löschen
 * nichts auf TESTING, und „Veröffentlichen" verweigerte die Deploy-Anfrage, obwohl Dev die
 * Löschung längst enthält.
 *
 * Bewusst ohne Unterscheidung „war nie generiert": ein geänderter, bereits veröffentlichter
 * Eintrag steht ebenfalls auf DRAFT. Im Zweifel entsteht eine Deploy-Anfrage, die nichts ändert.
 */
@Service
class PendingRemovalService(
    private val repo: PendingRemovalRepository,
) {
    /** Beim Löschen: ab jetzt fehlt der Eintrag auf Dev erst nach dem nächsten Generieren. */
    @Transactional
    fun record(scope: RemovalScope, entryKey: String) {
        repo.save(PendingRemoval(scope = scope, entryKey = entryKey))
    }

    /** Neu angelegt mit demselben Schlüssel — der neue Eintrag läuft selbst durch den Workflow. */
    @Transactional
    fun forget(scope: RemovalScope, entryKey: String) {
        repo.deleteAll(repo.findAllByScopeAndEntryKey(scope, entryKey))
    }

    fun testing(scope: RemovalScope): List<PendingRemoval> =
        repo.findAllByScopeInAndPublishState(setOf(scope), PublishState.TESTING).sortedBy { it.entryKey }

    /** Nach „Auf Dev generieren": DRAFT → TESTING. */
    @Transactional
    fun markTesting(scopes: Set<RemovalScope>): Int = promote(scopes, PublishState.DRAFT, PublishState.TESTING)

    /** Beim Veröffentlichen: TESTING → REVIEW. Zählt wie ein veröffentlichter Eintrag. */
    @Transactional
    fun publish(scope: RemovalScope): Int = promote(setOf(scope), PublishState.TESTING, PublishState.REVIEW)

    /** Nach dem Prod-Transfer ist die Löschung live — der Platzhalter hat ausgedient. */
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
