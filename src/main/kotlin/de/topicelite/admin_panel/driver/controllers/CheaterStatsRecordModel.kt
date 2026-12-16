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
 * Model-Attribute des CheaterStats-Blocks der Akte (`user/view.html`, `fragments/cheaterstats.html`) —
 * beim Seitenaufbau und nach einer AJAX-Prüfung. Die Namen müssen den `th:with`-Variablen der
 * parameterlosen Fragmente entsprechen
 */
class CheaterStatsRecordModel(
    private val entryRepository: CheaterStatsEntryRepository,
    private val snapshotRepository: CheaterStatsSnapshotRepository,
    private val policyService: CheaterStatsPolicyService,
    private val presentationService: CheaterStatsPresentationService,
) {

    /** Alle Karten des Security-Reiters beim Seitenaufbau. */
    fun addSecurityTab(model: Model, user: User, webUser: WebUser) {
        val entries = entryRepository.findByUserOrderByDetectedAtDesc(user)
        model.addAttribute("cheaterStatsEntries", entries)

        val snapshots = latestSnapshots(user)
        val policies = policyService.getPolicies()
        model.addAttribute("csSnapshots", snapshots)
        model.addAttribute("csPolicies", policies)
        // `CHECK_USER` hat einen eigenen Reiter („Server-Einträge") — er darf hier NICHT
        // mitlaufen, sonst steht dieselbe Abfrage zweimal auf der Seite.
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

    /** Fragment `serverPane` (Endpunkt `CHECK_USER`) nach einer Prüfung; ohne User der leere Stand. */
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

    /** Fragment `endpointCard` eines anderen Endpunkts nach einer Prüfung. */
    fun addEndpointCard(model: Model, user: User?, endpoint: CheaterStatsEndpoint) {
        val snapshots = user?.let { latestSnapshots(it) } ?: emptyMap()
        val policy = policyService.getPolicy(endpoint)
        model.addAttribute("csEp", endpoint)
        model.addAttribute("csSnap", snapshots[endpoint])
        model.addAttribute("csPol", policy)
        model.addAttribute("csCard", presentationService.buildCard(endpoint, snapshots[endpoint], policy))
    }

    /** Je Endpunkt der zuletzt gespeicherte Snapshot — eine Query, nicht eine je Endpunkt (sortiert `fetchedAt DESC`). */
    private fun latestSnapshots(user: User): Map<CheaterStatsEndpoint, CheaterStatsSnapshot> =
        snapshotRepository.findByUserOrderedForCards(user)
            .groupBy { it.endpoint }
            .mapValues { (_, list) -> list.first() }

    /**
     * „Zuletzt geprüft" bevorzugt aus dem Snapshot: der entsteht auch bei sauberem Ergebnis, die
     * Treffer-Einträge nur bei Treffern.
     */
    private fun lastChecked(snapshots: Map<CheaterStatsEndpoint, CheaterStatsSnapshot>, lastEntry: java.time.LocalDateTime?) =
        snapshots[CheaterStatsEndpoint.CHECK_USER]?.fetchedAt ?: lastEntry

    companion object {
        fun canRunChecks(webUser: WebUser): Boolean =
            webUser.permissions.canRunCheaterStatsChecks || webUser.administrator
    }
}
