package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsMetric
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes

/**
 * Die Schwellen **einer** Folge ([stage]) für **einen** Endpunkt. Drei Zeilen je Policy.
 *
 * ## Warum eine Zeile je Stufe statt zweier Spaltensätze auf der Policy
 * Flach wären das die 15 Schwellen mal drei Stufen — 45 Spalten auf einer Tabelle, und jede
 * weitere Folge (etwa „nur Ticket öffnen") wäre wieder eine Schemaänderung. So kostet eine neue
 * Stufe **einen** Enum-Wert, und der Auswerter bleibt symmetrisch: er bekommt eine Schwellenzeile
 * und sagt Ja oder Nein, ohne zu wissen, welche Folge daran hängt.
 *
 * ## Grundregel, unverändert: eine nicht gesetzte Schwelle löst NIE aus
 * Alle Felder sind nullable, und `null` heißt „zählt nicht mit" — nicht „egal welcher Wert".
 * Eine Zeile ohne jede Schwelle kann selbst mit [enabled] `true` niemanden treffen. Die
 * umgekehrte Voreinstellung wäre gefährlich: Wer eine Stufe scharf schaltet, ohne Schwellen zu
 * setzen, würde sonst auf **jedes** Ergebnis reagieren — auch auf das saubere.
 *
 * ## Mehrere gesetzte Schwellen sind ODER-verknüpft
 * Es reicht **eine** gerissene Schwelle. Das ist Absicht: die Kennzahlen eines Endpunkts sind
 * verschiedene Blickwinkel auf denselben Spieler (Risk-Score, Ban-Zahl, VAC), nicht Bedingungen,
 * die zusammen erfüllt sein müssen. Wer ein UND braucht, verteilt es auf zwei Endpunkte und
 * nutzt [de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode].
 */
@Entity
@Table(
    name = "config_cheater_stats_threshold",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_cs_threshold_policy_stage", columnNames = ["policy_id", "stage"]),
    ],
)
class CheaterStatsThreshold(

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "policy_id", nullable = false)
    var policy: CheaterStatsEndpointPolicy? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var stage: CheaterStatsActionStage = CheaterStatsActionStage.WARN,

    /**
     * Ist diese Folge scharf?
     *
     * Getrennt von „hat Schwellen", damit man eine eingestellte Fahrweise abschalten kann, ohne
     * die mühsam ermittelten Zahlen zu verlieren — und beim Wiedereinschalten steht alles noch da.
     */
    @Column(nullable = false)
    var enabled: Boolean = false,

    // ── checkUser ────────────────────────────────────────────────────────────
    /** Ab wie vielen Server-Einträgen (nach Abzug der ignorierten Server). */
    @Column(name = "min_server_count")
    var minServerCount: Int? = null,

    /**
     * Ab wie vielen Servern, auf denen der Spieler eine **belastende Rolle** trägt.
     *
     * Die schärfere Zählung: In der Praxis überwiegen Einträge ohne Aussage — auf Prod stehen
     * 317 Rollen „No Roles", 189 „Member" und 115 „Verified" gegenüber 39 „customer" und 5
     * „Reseller". Wer irgendwann in einem Shop-Discord war, hat einen Eintrag; wer dort **Kunde**
     * ist, hat eine Rolle dafür. Welche Rolle als belastend gilt, steht in
     * [CheaterStatsEndpointPolicy.flaggedRoleKeywords].
     */
    @Column(name = "min_flagged_server_count")
    var minFlaggedServerCount: Int? = null,

    // ── threadscore / ws ─────────────────────────────────────────────────────
    @Column(name = "min_threat_score")
    var minThreatScore: Int? = null,

    /**
     * **Höchst**wert, nicht Mindestwert: Trust ist umgekehrt gepolt, ein niedriger Wert ist der
     * schlechte. Trifft, wenn der gemessene Trust-Score **kleiner oder gleich** diesem Wert ist.
     */
    @Column(name = "max_trust_score")
    var maxTrustScore: Int? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "min_risk_level")
    var minRiskLevel: CheaterStatsRiskLevel? = null,

    // ── acbans ───────────────────────────────────────────────────────────────
    @Column(name = "min_risk_score")
    var minRiskScore: Double? = null,

    /**
     * `summary.customerGuilds` — in wie vielen Cheat-Shops der Spieler als **Kunde** geführt wird.
     *
     * Die aussagekräftigste Einzelzahl der ganzen API und bis hierher ungenutzt: sie unterscheidet
     * „war mal in dem Discord" von „hat dort gekauft", ohne dass man Rollennamen pflegen muss.
     */
    @Column(name = "min_customer_guilds")
    var minCustomerGuilds: Int? = null,

    @Column(name = "min_ban_count")
    var minBanCount: Int? = null,

    @Column(name = "min_active_ban_count")
    var minActiveBanCount: Int? = null,

    /** `summary.gameBans` — Spielsperren bei Steam (nicht VAC). */
    @Column(name = "min_game_bans")
    var minGameBans: Int? = null,

    /**
     * `summary.hwidCount` — Zahl bekannter Hardware-Kennungen.
     *
     * Viele HWIDs an einer Identität heißen in der Regel: gewechselte Hardware-Spoofer.
     */
    @Column(name = "min_hwid_count")
    var minHwidCount: Int? = null,

    /** `acbans.steam.banInfo.VACBanned` allein als Grund. */
    @Column(name = "on_vac_ban", nullable = false)
    var onVacBan: Boolean = false,

    // ── ws ───────────────────────────────────────────────────────────────────
    /** `ws.player.distinctServers` — auf wie vielen **verschiedenen** Servern gebannt. */
    @Column(name = "min_distinct_servers")
    var minDistinctServers: Int? = null,

    // ── ocean ────────────────────────────────────────────────────────────────
    /**
     * `ocean.relatedAccounts` — Zahl verknüpfter Zweitkonten.
     *
     * Bis v1.55.0 galt `OCEAN` als „Schema unbekannt, schlägt nie an". Die Prod-Antworten zeigen
     * `{"found": …, "relatedAccounts": [ … ], "message": …}` — damit ist die Zahl belegt und
     * keine Vermutung mehr.
     */
    @Column(name = "min_related_accounts")
    var minRelatedAccounts: Int? = null,

    // ── checkMessages ────────────────────────────────────────────────────────
    @Column(name = "min_message_hits")
    var minMessageHits: Int? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /**
     * Kann diese Stufe überhaupt etwas auslösen? Nur für die Anzeige — die eigentliche Prüfung
     * macht `CheaterStatsSignalEvaluator`.
     */
    val hasAnyThreshold: Boolean
        get() = minServerCount != null || minFlaggedServerCount != null || minThreatScore != null ||
            maxTrustScore != null || minRiskLevel != null || minRiskScore != null ||
            minCustomerGuilds != null || minBanCount != null || minActiveBanCount != null ||
            minGameBans != null || minHwidCount != null || onVacBan ||
            minDistinctServers != null || minRelatedAccounts != null || minMessageHits != null

    /** Scharf **und** mit mindestens einer Schwelle — nur dann passiert wirklich etwas. */
    val isArmed: Boolean get() = enabled && hasAnyThreshold

    // ── Brücke zur Oberfläche ────────────────────────────────────────────────
    // Die Konfigurationsseite rendert die Felder aus `CheaterStatsEndpoint.metrics` und kennt
    // die Kotlin-Namen nicht. Statt in Template und Controller je eine Liste von `th:if`-Zweigen
    // zu pflegen, übersetzt das Entity zwischen Kennzahl und Feld — an genau einer Stelle.

    /** Der eingestellte Zahlenwert einer Kennzahl, oder `null` wenn nicht gesetzt. */
    fun numberFor(metric: CheaterStatsMetric): Number? = when (metric) {
        CheaterStatsMetric.SERVER_COUNT -> minServerCount
        CheaterStatsMetric.FLAGGED_SERVER_COUNT -> minFlaggedServerCount
        CheaterStatsMetric.THREAT_SCORE -> minThreatScore
        CheaterStatsMetric.TRUST_SCORE_MAX -> maxTrustScore
        CheaterStatsMetric.RISK_SCORE -> minRiskScore
        CheaterStatsMetric.CUSTOMER_GUILDS -> minCustomerGuilds
        CheaterStatsMetric.BAN_COUNT -> minBanCount
        CheaterStatsMetric.ACTIVE_BAN_COUNT -> minActiveBanCount
        CheaterStatsMetric.GAME_BANS -> minGameBans
        CheaterStatsMetric.HWID_COUNT -> minHwidCount
        CheaterStatsMetric.DISTINCT_SERVERS -> minDistinctServers
        CheaterStatsMetric.RELATED_ACCOUNTS -> minRelatedAccounts
        CheaterStatsMetric.MESSAGE_HITS -> minMessageHits
        CheaterStatsMetric.RISK_LEVEL, CheaterStatsMetric.VAC_BAN -> null
    }

    /** Die eingestellte Risiko-Stufe — nur für [CheaterStatsMetric.RISK_LEVEL]. */
    fun levelFor(metric: CheaterStatsMetric): CheaterStatsRiskLevel? =
        if (metric == CheaterStatsMetric.RISK_LEVEL) minRiskLevel else null

    /** Der Zustand eines Häkchens — nur für [CheaterStatsMetric.VAC_BAN]. */
    fun flagFor(metric: CheaterStatsMetric): Boolean =
        if (metric == CheaterStatsMetric.VAC_BAN) onVacBan else false

    /**
     * Übernimmt einen Wert aus dem Formular.
     *
     * [raw] `null` oder leer heißt **Schwelle löschen** — das ist gewollt und der einzige Weg,
     * eine Schwelle wieder loszuwerden. Ein unlesbarer Wert wird ebenfalls zu `null`; die
     * Oberfläche lässt über `type="number"` nichts anderes zu, und ein stehengebliebener alter
     * Wert wäre schlechter als eine sichtbar leere Schwelle.
     */
    fun apply(metric: CheaterStatsMetric, raw: String?) {
        val text = raw?.trim().orEmpty()
        val int = text.toIntOrNull()
        val dbl = text.replace(',', '.').toDoubleOrNull()

        when (metric) {
            CheaterStatsMetric.SERVER_COUNT -> minServerCount = int
            CheaterStatsMetric.FLAGGED_SERVER_COUNT -> minFlaggedServerCount = int
            CheaterStatsMetric.THREAT_SCORE -> minThreatScore = int
            CheaterStatsMetric.TRUST_SCORE_MAX -> maxTrustScore = int
            CheaterStatsMetric.RISK_SCORE -> minRiskScore = dbl
            CheaterStatsMetric.CUSTOMER_GUILDS -> minCustomerGuilds = int
            CheaterStatsMetric.BAN_COUNT -> minBanCount = int
            CheaterStatsMetric.ACTIVE_BAN_COUNT -> minActiveBanCount = int
            CheaterStatsMetric.GAME_BANS -> minGameBans = int
            CheaterStatsMetric.HWID_COUNT -> minHwidCount = int
            CheaterStatsMetric.DISTINCT_SERVERS -> minDistinctServers = int
            CheaterStatsMetric.RELATED_ACCOUNTS -> minRelatedAccounts = int
            CheaterStatsMetric.MESSAGE_HITS -> minMessageHits = int
            CheaterStatsMetric.RISK_LEVEL -> minRiskLevel = CheaterStatsRiskLevel.fromApi(text)
            CheaterStatsMetric.VAC_BAN -> onVacBan = text.equals("true", ignoreCase = true)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsThreshold) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
