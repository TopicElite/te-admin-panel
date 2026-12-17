package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.CheaterStatsThreshold
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel

/**
 * The verdict of **one** endpoint about a player.
 *
 * [stage] is the **harshest** stage whose thresholds were crossed; `null` means no match.
 * [label] is human-readable because it ends up in the ban reason and the Discord message.
 * [reasonsByStage] records what **each** stage saw, so the user record can tell "triggered"
 * from "came close".
 */
data class CheaterStatsSignal(
    val endpoint: CheaterStatsEndpoint,
    val stage: CheaterStatsActionStage?,
    val label: String,
    val reasonsByStage: Map<CheaterStatsActionStage, String> = emptyMap(),
) {
    val matched: Boolean get() = stage != null

    /** A ban removes the player anyway, so [CheaterStatsActionStage.BAN] blocks as well. */
    val blocksConnect: Boolean
        get() = stage == CheaterStatsActionStage.BLOCK_CONNECT || stage == CheaterStatsActionStage.BAN

    val autoBan: Boolean get() = stage == CheaterStatsActionStage.BAN

    val warnOnly: Boolean get() = stage == CheaterStatsActionStage.WARN
}

/**
 * Evaluates a [CheaterStatsSnapshot] against the configured thresholds; pure logic so ban
 * decisions are unit-testable.
 *
 * - **An unset threshold never triggers**: an armed endpoint without thresholds hits nobody.
 * - **The harshest matching stage wins**: checked from [CheaterStatsActionStage.BAN] downwards.
 */
object CheaterStatsSignalEvaluator {

    fun evaluate(
        snapshot: CheaterStatsSnapshot,
        policy: CheaterStatsEndpointPolicy,
    ): CheaterStatsSignal {
        val reasonsByStage = mutableMapOf<CheaterStatsActionStage, String>()
        var hit: CheaterStatsActionStage? = null

        for (stage in CheaterStatsActionStage.bySeverityDesc) {
            val threshold = policy.threshold(stage) ?: continue
            if (!threshold.enabled) continue

            val reasons = match(snapshot, threshold)
            if (reasons.isNotEmpty()) {
                reasonsByStage[stage] = reasons.joinToString(", ")
                if (hit == null) hit = stage
            }
        }

        return CheaterStatsSignal(
            endpoint = snapshot.endpoint,
            stage = hit,
            label = hit?.let { reasonsByStage[it] } ?: "kein Treffer",
            reasonsByStage = reasonsByStage,
        )
    }

    /**
     * Which thresholds of this row the snapshot crosses. The metric-to-endpoint mapping lives only
     * here. One hit suffices, but all are listed so the ban reason shows what was seen.
     */
    private fun match(snapshot: CheaterStatsSnapshot, t: CheaterStatsThreshold): List<String> {
        val reasons = mutableListOf<String>()

        when (snapshot.endpoint) {
            CheaterStatsEndpoint.CHECK_USER -> {
                reasons.addIfAtLeast(snapshot.hitCount, t.minServerCount) { v, min -> "$v Server-Einträge (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.flaggedServerCount, t.minFlaggedServerCount) { v, min ->
                    "$v Server mit belastender Rolle (Schwelle $min)"
                }
            }

            CheaterStatsEndpoint.THREADSCORE -> {
                reasons.addIfAtLeast(snapshot.threatScore, t.minThreatScore) { v, min -> "Threat-Score $v (Schwelle $min)" }
                t.maxTrustScore?.let { max ->
                    snapshot.trustScore?.let { if (it <= max) reasons += "Trust-Score $it (Höchstwert $max)" }
                }
                matchRiskLevel(snapshot.riskLevel, t.minRiskLevel)?.let { reasons += it }
            }

            CheaterStatsEndpoint.ACBANS -> {
                reasons.addIfAtLeast(snapshot.riskScore, t.minRiskScore) { v, min -> "Risk-Score $v (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.customerGuilds, t.minCustomerGuilds) { v, min -> "Kunde in $v Cheat-Shops (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.banCountTotal, t.minBanCount) { v, min -> "$v Bans (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.gameBans, t.minGameBans) { v, min -> "$v Spielsperren (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.hwidCount, t.minHwidCount) { v, min -> "$v bekannte HWIDs (Schwelle $min)" }
                matchRiskLevel(snapshot.riskLevel, t.minRiskLevel)?.let { reasons += it }
                if (t.onVacBan && snapshot.vacBanned == true) reasons += "VAC-Bann bei Steam"
            }

            CheaterStatsEndpoint.WS -> {
                reasons.addIfAtLeast(snapshot.threatScore, t.minThreatScore) { v, min -> "Threat-Score $v (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.banCountActive, t.minActiveBanCount) { v, min -> "$v aktive Bans (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.banCountTotal, t.minBanCount) { v, min -> "$v Bans gesamt (Schwelle $min)" }
                reasons.addIfAtLeast(snapshot.distinctServers, t.minDistinctServers) { v, min -> "gebannt auf $v Servern (Schwelle $min)" }
                matchRiskLevel(snapshot.riskLevel, t.minRiskLevel)?.let { reasons += it }
            }

            CheaterStatsEndpoint.CHECK_MESSAGES ->
                reasons.addIfAtLeast(snapshot.hitCount, t.minMessageHits) { v, min -> "$v Nachrichten-Treffer (Schwelle $min)" }

            CheaterStatsEndpoint.OCEAN ->
                reasons.addIfAtLeast(snapshot.relatedAccounts, t.minRelatedAccounts) { v, min -> "$v verknüpfte Zweitkonten (Schwelle $min)" }

            // Administrative query, says nothing about a player.
            CheaterStatsEndpoint.APIKEY_STATS -> Unit
        }

        return reasons
    }

    private fun <T : Comparable<T>> MutableList<String>.addIfAtLeast(value: T?, min: T?, describe: (T, T) -> String) {
        if (min != null && value != null && value >= min) add(describe(value, min))
    }

    private fun matchRiskLevel(actual: String?, min: CheaterStatsRiskLevel?): String? {
        if (min == null) return null
        val level = CheaterStatsRiskLevel.fromApi(actual) ?: return null
        return if (level.atLeast(min)) "Risiko ${level.displayName} (Schwelle ${min.displayName})" else null
    }

    /**
     * How many `checkUser` entries count as **incriminating** ([rolesPerServer] = role names per
     * server):
     * 1. Flagged keywords set → **allow list**: only an entry with such a role counts.
     * 2. Otherwise neutral keywords → **deny list**: an entry with only neutral roles does not count.
     * 3. No list → every entry counts.
     *
     * Matching is a lowercase **substring** match: `customer` finds "Customers" and
     * "» customer role", because shop server role names are full of symbols and prefixes.
     */
    fun countFlaggedServers(
        rolesPerServer: List<List<String>>,
        flaggedKeywords: Set<String>,
        neutralKeywords: Set<String>,
    ): Int {
        val flagged = flaggedKeywords.map { it.trim().lowercase() }.filter { it.isNotBlank() }
        val neutral = neutralKeywords.map { it.trim().lowercase() }.filter { it.isNotBlank() }

        return rolesPerServer.count { roles ->
            val names = roles.map { it.lowercase() }
            when {
                flagged.isNotEmpty() -> names.any { name -> flagged.any { name.contains(it) } }
                neutral.isNotEmpty() -> !names.all { name -> neutral.any { name.contains(it) } }
                else -> true
            }
        }
    }

    /**
     * Combines the individual verdicts into a ban decision.
     *
     * For [CheaterStatsBanTriggerMode.ALL_SIGNALS] only endpoints that actually ran count;
     * otherwise a skipped endpoint (budget, time limit) could prevent a ban the available data
     * clearly justifies.
     */
    fun shouldBan(
        signals: List<CheaterStatsSignal>,
        mode: CheaterStatsBanTriggerMode,
        minSignalCount: Int,
    ): Boolean {
        val banSignals = signals.filter { it.autoBan }
        if (banSignals.isEmpty()) return false

        return when (mode) {
            CheaterStatsBanTriggerMode.ANY_SIGNAL -> true
            CheaterStatsBanTriggerMode.MIN_SIGNAL_COUNT -> banSignals.size >= minSignalCount.coerceAtLeast(1)
            CheaterStatsBanTriggerMode.ALL_SIGNALS -> {
                val candidates = signals.filter { it.endpoint != CheaterStatsEndpoint.APIKEY_STATS }
                candidates.isNotEmpty() && candidates.all { it.matched }
            }
        }
    }
}
