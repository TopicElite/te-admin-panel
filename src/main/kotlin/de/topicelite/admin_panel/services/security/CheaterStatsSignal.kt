package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.CheaterStatsThreshold
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel

/**
 * Das Urteil **eines** Endpunkts über einen Spieler.
 *
 * [stage] ist die **härteste** Folge, deren Schwellen gerissen wurden; `null` heißt „kein
 * Treffer". [label] ist menschenlesbar („3 Server-Einträge (Schwelle 1)"), weil es in Ban-Grund
 * und Discord-Meldung landet. [reasonsByStage] hält fest, was **jede** Stufe gesehen hat, damit
 * die Nutzerakte „hat ausgelöst" von „war knapp davor" unterscheiden kann.
 */
data class CheaterStatsSignal(
    val endpoint: CheaterStatsEndpoint,
    val stage: CheaterStatsActionStage?,
    val label: String,
    val reasonsByStage: Map<CheaterStatsActionStage, String> = emptyMap(),
) {
    val matched: Boolean get() = stage != null

    /** Ein Bann wirft den Spieler ohnehin heraus, deshalb blockt [CheaterStatsActionStage.BAN] mit. */
    val blocksConnect: Boolean
        get() = stage == CheaterStatsActionStage.BLOCK_CONNECT || stage == CheaterStatsActionStage.BAN

    val autoBan: Boolean get() = stage == CheaterStatsActionStage.BAN

    val warnOnly: Boolean get() = stage == CheaterStatsActionStage.WARN
}

/**
 * Wertet einen [CheaterStatsSnapshot] gegen die konfigurierten Schwellen aus; reine Logik, damit
 * Ban-Entscheidungen im Unit-Test durchspielbar sind (`CheaterStatsSignalEvaluatorTest`).
 *
 * - **Eine nicht gesetzte Schwelle löst nie aus**: ein scharf geschalteter Endpunkt ohne Schwellen
 *   trifft niemanden.
 * - **Die härteste zutreffende Stufe gewinnt**: geprüft wird von [CheaterStatsActionStage.BAN]
 *   abwärts.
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
     * Welche Schwellen dieser Zeile der Snapshot reißt. Die Zuordnung Kennzahl ↔ Endpunkt steht
     * nur hier. Es reicht ein Treffer, genannt werden alle, damit der Ban-Grund zeigt, was gesehen wurde.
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

            // Reine Verwaltungsabfrage, sagt nichts über einen Spieler.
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
     * Wie viele der `checkUser`-Einträge als **belastend** gelten ([rolesPerServer] = Rollennamen je
     * Server):
     * 1. Belastende Stichwörter gepflegt → **Positivliste**: nur ein Eintrag mit einer solchen Rolle zählt.
     * 2. Sonst neutrale Stichwörter → **Negativliste**: ein Eintrag mit ausnahmslos neutralen Rollen zählt nicht.
     * 3. Keine Liste → jeder Eintrag zählt.
     *
     * Verglichen wird als **Teiltreffer** in Kleinschreibung: `customer` findet „Customers" und
     * „» customer role", weil die Rollennamen der Shop-Server voller Sonderzeichen und Präfixe
     * stecken („・ User", „➜| User", „» Verified").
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
     * Führt die Einzelurteile zu einer Ban-Entscheidung zusammen.
     *
     * Bei [CheaterStatsBanTriggerMode.ALL_SIGNALS] zählen nur Endpunkte, die überhaupt gelaufen
     * sind — sonst könnte ein übersprungener Endpunkt (Budget, Zeitlimit) einen Bann verhindern,
     * den die vorhandenen Daten klar rechtfertigen.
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
