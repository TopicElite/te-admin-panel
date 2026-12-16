package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import org.hibernate.Length

/**
 * Das Ergebnis **eines** CheaterStats-Abrufs für **einen** Spieler.
 *
 * ## Warum eine Tabelle für alle Endpunkte
 * Die sieben Antwortformate werden **gelesen und angezeigt, nicht gejoint**. Sieben Tabellen
 * hießen sieben Repositories, sieben Mapper und sieben Migrationen bei jeder Schemaänderung des
 * Anbieters — für Daten, die am Ende nur als Karte in der Nutzerakte landen.
 *
 * Abgefragt werden muss nur das, was Ban-Schwellen und Sortierung brauchen; genau das steht als
 * eigene Spalte da ([threadScore] … [vacBanned]). Alles Übrige liegt in [rawJson] und ist damit
 * gegen Schemaänderungen immun — und zugleich das Beweismittel, wenn etwas an CheaterStats
 * gemeldet werden muss.
 *
 * ## `cheater_stats_entries` bleibt daneben bestehen
 * Die alte Tabelle ist der **normalisierte** Treffer-Speicher für `checkUser` (Server + Rollen,
 * je Spieler und Server eine Zeile) und trägt den Ban-Fallback bei API-Ausfall. Sie wird
 * weiterhin gefüllt; der Snapshot tritt daneben, nicht an ihre Stelle.
 *
 * > **Nebeneffekt, der einen Altmangel behebt:** Auch ein **sauberes** Ergebnis schreibt einen
 * > Snapshot (`found = false`, `hitCount = 0`). Bisher kam „Letzte Prüfung" aus
 * > `max(entries.lastChecked)` — ein Spieler ohne Treffer zeigte darum für immer „Noch nie
 * > geprüft", egal wie oft man ihn geprüft hatte.
 */
@Entity
@Table(
    name = "cheater_stats_snapshots",
    indexes = [
        Index(name = "idx_cs_snapshot_user_endpoint", columnList = "user_id,endpoint,fetched_at"),
        Index(name = "idx_cs_snapshot_fetched", columnList = "fetched_at"),
    ],
)
class CheaterStatsSnapshot(

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    var user: User,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    /** Der gesendete Wert — Discord-ID, Lizenz oder Name (bei `ws` frei wählbar). */
    @Column(name = "query_value", nullable = false, length = 200)
    var queryValue: String,

    /** Nur `checkMessages`: nach welchem Stichwort gesucht wurde. */
    @Column(name = "query_keyword", length = 200)
    var queryKeyword: String? = null,

    @Column(name = "fetched_at", nullable = false)
    var fetchedAt: LocalDateTime = utcNow(),

    /** Hat die API überhaupt etwas zu dem Spieler gefunden? */
    @Column(nullable = false)
    var found: Boolean = false,

    /** Anzahl der Fundstücke — Server, Nachrichten oder Bans, je nach Endpunkt. */
    @Column(name = "hit_count", nullable = false)
    var hitCount: Int = 0,

    /**
     * Preis **zum Abrufzeitpunkt**, nicht aus dem Enum nachgeschlagen. Ändert CheaterStats die
     * Preisliste, bliebe die Verbrauchshistorie sonst rückwirkend falsch.
     */
    @Column(name = "token_cost", nullable = false)
    var tokenCost: Int = 0,

    /** `connect` | `panel` | `scheduler` — Muster wie `ImmigrationLog.source`. */
    @Column(nullable = false, length = 20)
    var source: String = "connect",

    /** Wer die Prüfung ausgelöst hat; `null` bei Connect und Scheduler. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by_id")
    var triggeredBy: WebUser? = null,

    // ── Kennzahlen: nullable, je Endpunkt befüllt ────────────────────────────
    /** `threadscore` bzw. `ws.player.threatScore`. */
    @Column(name = "threat_score")
    var threatScore: Int? = null,

    @Column(name = "trust_score")
    var trustScore: Int? = null,

    @Column(name = "confidence")
    var confidence: Int? = null,

    /** `acbans.summary.riskScore` — als Double, die API liefert Nachkommastellen. */
    @Column(name = "risk_score")
    var riskScore: Double? = null,

    /** Normalisiert auf Großbuchstaben, damit Vergleiche nicht an Schreibweisen scheitern. */
    @Column(name = "risk_level", length = 32)
    var riskLevel: String? = null,

    @Column(name = "ban_count_total")
    var banCountTotal: Int? = null,

    @Column(name = "ban_count_active")
    var banCountActive: Int? = null,

    @Column(name = "vac_banned")
    var vacBanned: Boolean? = null,

    /**
     * `acbans.summary.customerGuilds` — in wie vielen Cheat-Shops der Spieler als **Kunde**
     * geführt wird. Die trennschärfste Einzelzahl der API: sie unterscheidet „war mal in dem
     * Discord" von „hat dort gekauft".
     */
    @Column(name = "customer_guilds")
    var customerGuilds: Int? = null,

    /** `acbans.summary.serversVisited`. */
    @Column(name = "servers_visited")
    var serversVisited: Int? = null,

    /** `acbans.summary.gameBans` — Spielsperren bei Steam, getrennt von VAC. */
    @Column(name = "game_bans")
    var gameBans: Int? = null,

    /** `acbans.summary.hwidCount` — Zahl bekannter Hardware-Kennungen. */
    @Column(name = "hwid_count")
    var hwidCount: Int? = null,

    /** `ws.player.distinctServers` — auf wie vielen verschiedenen Servern gebannt. */
    @Column(name = "distinct_servers")
    var distinctServers: Int? = null,

    /** `ocean.relatedAccounts` — Zahl verknüpfter Zweitkonten. */
    @Column(name = "related_accounts")
    var relatedAccounts: Int? = null,

    /**
     * `checkUser`: wie viele der [hitCount] Server eine **belastende Rolle** tragen.
     *
     * Wird beim Abruf mit den **dann geltenden** Rollen-Stichwörtern berechnet und
     * mitgeschrieben — wie [tokenCost] eine Momentaufnahme. Wer die Stichwortlisten ändert,
     * ändert damit nicht rückwirkend alte Snapshots; der neue Wert gilt ab der nächsten Prüfung.
     * Die Alternative wäre, bei jeder Anzeige neu über die Rollen zu laufen — dann stünde in der
     * Ban-Begründung eine andere Zahl als die, die den Bann ausgelöst hat.
     */
    @Column(name = "flagged_server_count")
    var flaggedServerCount: Int? = null,

    /**
     * Die vollständige Antwort. `LONGTEXT`, aber vom Service auf ~60 000 Zeichen gekappt — eine
     * durchgedrehte Antwort soll keine Zeile sprengen.
     */
    @Column(name = "raw_json", length = Length.LONG32)
    var rawJson: String? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsSnapshot) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
