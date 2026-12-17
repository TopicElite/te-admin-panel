package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.repositories.CheaterStatsSnapshotRepository
import de.topicelite.admin_panel.services.security.CheaterStatsPolicyService
import de.topicelite.admin_panel.services.security.CheaterStatsPresentationService
import org.springframework.ui.Model

/**
 * Model attributes of the record's CheaterStats block (`user/view.html`, `fragments/cheaterstats.html`) —
 * on page load and after an AJAX check. The names must match the `th:with` variables of the
 * parameterless fragments.
 */
class CheaterStatsRecordModel(
    private val entryRepository: CheaterStatsEntryRepository,
    private val snapshotRepository: CheaterStatsSnapshotRepository,
    private val policyService: CheaterStatsPolicyService,
    private val presentationService: CheaterStatsPresentationService,
) {

    /** All cards of the security tab on page load. */
    fun addSecurityTab(model: Model, user: User, webUser: WebUser) {
        val entries = entryRepository.findByUserOrderByDetectedAtDesc(user)
        model.addAttribute("cheaterStatsEntries", entries)

        val snapshots = latestSnapshots(user)
        val policies = policyService.getPolicies()
        model.addAttribute("csSnapshots", snapshots)
        model.addAttribute("csPolicies", policies)
        // `CHECK_USER` has its own tab ("Server entries") — it must NOT run here too,
        // otherwise the same query appears twice on the page.
        model.addAttribute(
            "csOtherEndpoints",
            CheaterStatsEndpoint.entries.filter {
                it != CheaterStatsEndpoint.APIKEY_STATS && it != CheaterStatsEndpoint.CHECK_USER
            },
        )
        model.addAttribute("csCheckUserPolicy", policies[CheaterStatsEndpoint.CHECK_USER])
        model.addAttribute("csCheckUserSnapshot", snapshots[CheaterStatsEndpoint.CHECK_USER])
        model.addAttribute("csCheckUserCost", CheaterStatsEndpoint.CHECK_USER.tokenCost)

        val csCards = CheaterStatsEndpoint.entries.associateWith { ep ->
            presentationService.buildCard(ep, snapshots[ep], policies[ep])
        }
        model.addAttribute("csCards", csCards)
        model.addAttribute("csCheckUserCard", csCards[CheaterStatsEndpoint.CHECK_USER])
        model.addAttribute("csConfig", policyService.getConfig())
        model.addAttribute("canRunCsChecks", canRunChecks(webUser))
        model.addAttribute("cheaterStatsLastChecked", lastChecked(snapshots, entries.maxOfOrNull { it.lastChecked }))
    }

    /** Fragment `serverPane` (endpoint `CHECK_USER`) after a check; without a user the empty state. */
    fun addServerPane(model: Model, user: User?) {
        val snapshots = user?.let { latestSnapshots(it) } ?: emptyMap()
        val entries = user?.let { entryRepository.findByUserOrderByDetectedAtDesc(it) } ?: emptyList()
        model.addAttribute("cheaterStatsEntries", entries)
        model.addAttribute("cheaterStatsLastChecked", lastChecked(snapshots, entries.maxOfOrNull { it.lastChecked }))
        val policy = policyService.getPolicy(CheaterStatsEndpoint.CHECK_USER)
        model.addAttribute("csCheckUserPolicy", policy)
        model.addAttribute("csCheckUserSnapshot", snapshots[CheaterStatsEndpoint.CHECK_USER])
        model.addAttribute("csCheckUserCost", CheaterStatsEndpoint.CHECK_USER.tokenCost)
        model.addAttribute(
            "csCheckUserCard",
            presentationService.buildCard(CheaterStatsEndpoint.CHECK_USER, snapshots[CheaterStatsEndpoint.CHECK_USER], policy),
        )
    }

    /** Fragment `endpointCard` of another endpoint after a check. */
    fun addEndpointCard(model: Model, user: User?, endpoint: CheaterStatsEndpoint) {
        val snapshots = user?.let { latestSnapshots(it) } ?: emptyMap()
        val policy = policyService.getPolicy(endpoint)
        model.addAttribute("csEp", endpoint)
        model.addAttribute("csSnap", snapshots[endpoint])
        model.addAttribute("csPol", policy)
        model.addAttribute("csCard", presentationService.buildCard(endpoint, snapshots[endpoint], policy))
    }

    /** Latest stored snapshot per endpoint — one query, not one per endpoint (sorted `fetchedAt DESC`). */
    private fun latestSnapshots(user: User): Map<CheaterStatsEndpoint, CheaterStatsSnapshot> =
        snapshotRepository.findByUserOrderedForCards(user)
            .groupBy { it.endpoint }
            .mapValues { (_, list) -> list.first() }

    /**
     * "Last checked" preferably from the snapshot: it is created for clean results too, hit entries
     * only for hits.
     */
    private fun lastChecked(snapshots: Map<CheaterStatsEndpoint, CheaterStatsSnapshot>, lastEntry: java.time.LocalDateTime?) =
        snapshots[CheaterStatsEndpoint.CHECK_USER]?.fetchedAt ?: lastEntry

    companion object {
        fun canRunChecks(webUser: WebUser): Boolean =
            webUser.permissions.canRunCheaterStatsChecks || webUser.administrator
    }
}
