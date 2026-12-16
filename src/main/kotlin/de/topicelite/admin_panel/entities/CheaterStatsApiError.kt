package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import org.hibernate.Length

/**
 * Ein Fehler der CheaterStats-API — so festgehalten, dass er an den Anbieter weitergegeben
 * werden kann.
 *
 * Vor v1.49.6 gab es davon **nichts**: ein fehlgeschlagener Aufruf hinterließ eine
 * `logger.warn`-Zeile und der Downtime-Zustand lebte in zwei `@Volatile`-Feldern, die ein
 * Neustart zurücksetzte. Beim Support von CheaterStats nachzufragen war damit unmöglich —
 * niemand konnte sagen, wann, wie oft und mit welcher Antwort es geknallt hat.
 *
 * ## Eine Zeile je Fehlerbild, nicht je Aufruf
 * Bei einem Ausfall würde ein Log-je-Aufruf die Tabelle im Sekundentakt fluten, ausgerechnet
 * während des Vorfalls. Stattdessen wird auf `(endpoint, errorType, httpStatus)` innerhalb eines
 * rollenden Fensters zusammengefasst und [occurrenceCount] hochgezählt. Das Ergebnis ist zugleich
 * die Zahl, nach der der Support als Erstes fragt: „wie oft, seit wann?"
 *
 * ⚠️ [requestUrl] wird **redigiert** gespeichert. Der API-Token steht zwar im Header und nicht in
 * der URL, aber die Query enthält Discord-IDs und die URL landet sowohl im Panel als auch in
 * einer Discord-Nachricht — was hier hineingeschrieben wird, ist damit faktisch öffentlich.
 */
@Entity
@Table(
    name = "cheater_stats_api_errors",
    indexes = [
        Index(name = "idx_cs_error_dedup", columnList = "endpoint,error_type,http_status,last_occurred_at"),
        Index(name = "idx_cs_error_last", columnList = "last_occurred_at"),
    ],
)
class CheaterStatsApiError(

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "error_type", nullable = false)
    var errorType: CheaterStatsErrorType,

    /** `null` bei Timeout/Connection refused — dann gab es nie eine HTTP-Antwort. */
    @Column(name = "http_status")
    var httpStatus: Int? = null,

    @Column(nullable = false, length = 500)
    var message: String = "",

    /** Antwort-Body, gekappt — das eigentliche Beweismittel für den CheaterStats-Support. */
    @Column(name = "response_body", length = Length.LONG32)
    var responseBody: String? = null,

    /** Aufgerufene URL, **ohne** Zugangsdaten (siehe Klassen-KDoc). */
    @Column(name = "request_url", length = 500)
    var requestUrl: String? = null,

    /** Der abgefragte Wert (Discord-ID, Lizenz, Name) — für die Reproduktion beim Anbieter. */
    @Column(name = "query_value", length = 200)
    var queryValue: String? = null,

    /** Betroffener Spieler, falls der Fehler bei einer konkreten Prüfung auftrat. */
    @Column(name = "affected_discord_id")
    var affectedDiscordId: Long? = null,

    @Column(name = "first_occurred_at", nullable = false)
    var firstOccurredAt: LocalDateTime = utcNow(),

    @Column(name = "last_occurred_at", nullable = false)
    var lastOccurredAt: LocalDateTime = utcNow(),

    @Column(name = "occurrence_count", nullable = false)
    var occurrenceCount: Int = 1,

    /** `connect` | `panel` | `scheduler` — Muster wie `ImmigrationLog.source`. */
    @Column(nullable = false, length = 20)
    var source: String = "connect",

    /** Wer die Prüfung ausgelöst hat; `null` bei Connect und Scheduler. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by_id")
    var triggeredBy: WebUser? = null,

    /** Gesetzt, sobald jemand den Fehler an CheaterStats gemeldet hat. */
    @Column(name = "acknowledged_at")
    var acknowledgedAt: LocalDateTime? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acknowledged_by_id")
    var acknowledgedBy: WebUser? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Erledigt = an den Anbieter gemeldet. Rein informativ, unterdrückt keine Meldungen. */
    val acknowledged: Boolean get() = acknowledgedAt != null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsApiError) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
