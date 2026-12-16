package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate

/**
 * Token-Verbrauch je **Tag, Endpunkt und Quelle**.
 *
 * Muster wie [TicketMessageDailyCount] und aus demselben Grund: Ein Log je Aufruf wäre bei jedem
 * Spieler-Connect eine Zeile — Zehntausende im Monat, ohne dass eine Auswertung die Einzelwerte
 * je bräuchte. Wochen und Monate brechen ohnehin auf Tagesgrenzen, damit ist der Tageszähler für
 * jede Auswertung exakt.
 *
 * „Wer hat geklickt" geht dabei **nicht** verloren: das steht auf dem
 * [CheaterStatsSnapshot.triggeredBy] des einzelnen Abrufs.
 *
 * Die Aufschlüsselung nach [source] ist der eigentliche Erkenntnisgewinn — sie beantwortet, ob
 * das Kontingent vom automatischen Connect-Check oder von manuellen Panel-Prüfungen aufgebraucht
 * wird. Ohne diese Trennung sieht man nur, *dass* es leer ist.
 */
@Entity
@Table(
    name = "cheater_stats_usage_daily",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_cs_usage_day", columnNames = ["usage_date", "endpoint", "source"])
    ],
)
class CheaterStatsUsageDaily(

    @Column(name = "usage_date", nullable = false)
    var usageDate: LocalDate,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    var endpoint: CheaterStatsEndpoint,

    /** `connect` | `panel` | `scheduler`. */
    @Column(nullable = false, length = 20)
    var source: String,

    @Column(name = "call_count", nullable = false)
    var callCount: Int = 0,

    /** Summe der Token-Kosten — **nicht** `callCount * tokenCost` rechnen, siehe Enum-KDoc. */
    @Column(name = "token_cost", nullable = false)
    var tokenCost: Int = 0,

    /** Fehlgeschlagene Aufrufe. Zählen mit, weil auch sie Kontingent kosten können. */
    @Column(name = "error_count", nullable = false)
    var errorCount: Int = 0,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsUsageDaily) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
