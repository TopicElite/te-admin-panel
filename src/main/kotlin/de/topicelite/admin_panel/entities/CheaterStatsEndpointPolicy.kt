package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsCheckMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.hibernate.Length

/**
 * Was mit **einem** CheaterStats-Endpunkt passieren soll: ob er läuft, wann, und was ein Treffer
 * auslöst. Eine Zeile je Endpunkt.
 *
 * ## Warum eigene Tabelle statt Spalten auf `config_cheater_stats`
 * Flach wären das ~35 zusätzliche Spalten auf einer bestehenden Tabelle und ebenso viele
 * `@RequestParam` in der Speichern-Route — ausgerechnet in der Methode, in der schon einmal ein
 * Parameter still verschwunden ist und die Ignorierliste geleert hat. So kommt ein neuer
 * Endpunkt mit **einem** Enum-Wert aus: die Zeile wird beim Lesen geseedet, das Template rendert
 * sie per `th:each` automatisch mit.
 *
 * ## Die Folgen hängen seit v1.56.0 an [thresholds], nicht mehr an dieser Zeile
 * Vorher gab es **einen** Schwellensatz und zwei Häkchen darauf (`blocksConnect`,
 * `autoBanEnabled`). „Ab einem Eintrag abweisen, ab zweien bannen" ließ sich damit nicht sagen.
 * Jetzt trägt jede [CheaterStatsActionStage] ihre eigenen Zahlen; hier bleibt nur, **ob und wann**
 * der Endpunkt überhaupt abgerufen wird.
 */
@Entity
@Table(
    name = "config_cheater_stats_endpoint",
    uniqueConstraints = [UniqueConstraint(name = "uk_cs_policy_endpoint", columnNames = ["endpoint"])],
)
class CheaterStatsEndpointPolicy(

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var mode: CheaterStatsCheckMode = CheaterStatsCheckMode.DISABLED,

    /**
     * Die drei Folgen mit ihren Schwellen — [CheaterStatsActionStage.WARN],
     * [CheaterStatsActionStage.BLOCK_CONNECT], [CheaterStatsActionStage.BAN].
     *
     * `EAGER`, weil die Policies im Connect-Pfad gelesen und **außerhalb** der Session an den
     * zustandslosen Auswerter gereicht werden; ein Lazy-Zugriff scheiterte dort. Es sind drei
     * Zeilen je Endpunkt, also gut zwei Dutzend insgesamt.
     *
     * `Set` statt `List` ist Pflicht: Zusammen mit den drei `@ElementCollection`-Feldern unten
     * hätte Hibernate sonst mehrere EAGER-Bags zu laden und wirft `MultipleBagFetchException`.
     */
    @OneToMany(mappedBy = "policy", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.EAGER)
    var thresholds: MutableSet<CheaterStatsThreshold> = mutableSetOf(),

    /**
     * Rollen, die einen `checkUser`-Eintrag zu einem **belastenden** machen — Teiltreffer,
     * Groß-/Kleinschreibung egal.
     *
     * Ist die Liste gepflegt, wirkt sie als **Positivliste**: nur Einträge mit einer solchen
     * Rolle zählen für `minFlaggedServerCount`. Ist sie leer, entscheidet [neutralRoleKeywords];
     * sind beide leer, zählt jeder Eintrag — das ist das Verhalten von vor v1.56.0.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "config_cheater_stats_flagged_roles",
        joinColumns = [JoinColumn(name = "policy_id")],
    )
    @Column(name = "keyword")
    var flaggedRoleKeywords: MutableSet<String> = mutableSetOf(),

    /**
     * Rollen ohne Aussagewert (`member`, `verified`, `no roles`).
     *
     * Wirkt nur, solange [flaggedRoleKeywords] leer ist, und dann als **Negativliste**: ein
     * Eintrag, dessen Rollen alle hier stehen, gilt als unbelastet. Ein Spieler ohne jede Rolle
     * auf dem Server trägt in den Daten die Rolle „No Roles" — die ist damit ganz normal
     * erfassbar.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "config_cheater_stats_neutral_roles",
        joinColumns = [JoinColumn(name = "policy_id")],
    )
    @Column(name = "keyword")
    var neutralRoleKeywords: MutableSet<String> = mutableSetOf(),

    /**
     * Stichwörter für `checkMessages`. Bewusst **global** konfiguriert und nicht je Prüfung frei
     * wählbar — sonst könnte jeder mit Prüfrecht die Regel aushebeln, indem er nach etwas
     * Harmlosem sucht (dieselbe Begründung wie bei `TwitchNotifyConfig.titleWhitelist`).
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "config_cheater_stats_endpoint_keywords",
        joinColumns = [JoinColumn(name = "policy_id")],
    )
    @Column(name = "keyword")
    var messageKeywords: MutableSet<String> = mutableSetOf(),

    @Column(length = Length.LONG32)
    var notes: String? = null,

    // ────────────────────────────────────────────────────────────────────────
    // Altbestand aus der Zeit vor den Stufen. NUR NOCH FÜR DIE ÜBERNAHME.
    //
    // `CheaterStatsPolicyService.ensureStages()` liest diese Felder einmalig und legt daraus die
    // drei Stufen-Zeilen an; danach wertet sie niemand mehr aus. Sie bleiben stehen, bis die
    // Übernahme auf Produktiv nachweislich gelaufen ist — die Spalten sind `NOT NULL` ohne
    // Default, ein Entfernen aus dem Entity ohne begleitendes `ALTER TABLE` würde jedes künftige
    // INSERT einer neuen Policy-Zeile scheitern lassen (NOT-NULL-Fallstrick, `datenmodell.md`).
    // ────────────────────────────────────────────────────────────────────────

    @Column(name = "blocks_connect", nullable = false)
    var legacyBlocksConnect: Boolean = false,

    @Column(name = "auto_ban_enabled", nullable = false)
    var legacyAutoBanEnabled: Boolean = false,

    @Column(name = "min_server_count")
    var legacyMinServerCount: Int? = null,

    @Column(name = "min_threat_score")
    var legacyMinThreatScore: Int? = null,

    @Column(name = "min_risk_score")
    var legacyMinRiskScore: Double? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "min_risk_level")
    var legacyMinRiskLevel: CheaterStatsRiskLevel? = null,

    @Column(name = "min_ban_count")
    var legacyMinBanCount: Int? = null,

    @Column(name = "min_active_ban_count")
    var legacyMinActiveBanCount: Int? = null,

    @Column(name = "ban_on_vac_ban", nullable = false)
    var legacyBanOnVacBan: Boolean = false,

    @Column(name = "min_message_hits")
    var legacyMinMessageHits: Int? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Die Schwellen einer Stufe, oder `null` wenn die Zeile (noch) nicht existiert. */
    fun threshold(stage: CheaterStatsActionStage): CheaterStatsThreshold? =
        thresholds.firstOrNull { it.stage == stage }

    /** Stufen, die scharf sind **und** eine Schwelle tragen — härteste zuerst. */
    val armedStages: List<CheaterStatsActionStage>
        get() = CheaterStatsActionStage.bySeverityDesc.filter { threshold(it)?.isArmed == true }

    /** Löst dieser Endpunkt derzeit überhaupt irgendetwas aus? Nur für die Anzeige. */
    val hasAnyArmedStage: Boolean get() = armedStages.isNotEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsEndpointPolicy) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
