package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime

@Entity
@Table(name = "config_cheater_stats")
class CheaterStatsConfig(
    // Address, token and on/off are settings (`CheaterStatsConnection`, Settings → Integrationen).

    /**
     * Von Hand gepflegtes Ablaufdatum. Nur noch **Override** — die verlässliche Quelle ist
     * `CheaterStatsKeyStatus.effectiveExpiry` aus `apikeystats`, das nichts kostet und nicht
     * driftet.
     */
    var tokenExpiresAt: LocalDateTime? = null,

    /** Globaler **Not-Aus** für Auto-Bans; wird mit dem Flag der jeweiligen Policy ge-UND-et. */
    var autoBanEnabled: Boolean = true,

    /**
     * Höchstkosten je Endpunkt, der **automatisch beim Connect** laufen darf.
     *
     * Die eigentliche Schutzschicht gegen die 25-Token-Endpunkte: `acbans` und `ws` fallen damit
     * schon bei der Auswahl heraus, und die Config-Oberfläche graut „Automatisch beim Verbinden"
     * für sie aus. Wer sie trotzdem automatisch fahren will, muss **bewusst** das Budget anheben —
     * statt versehentlich ein Dropdown zu verstellen.
     */
    @Column(name = "connect_token_budget", nullable = false)
    var connectTokenBudget: Int = 5,

    /**
     * Zeitbudget für **alle** CheaterStats-Aufrufe eines Connects, in Millisekunden.
     *
     * Verhindert, dass die Prüfdauer linear mit der Zahl der Endpunkte wächst: Ist das Budget
     * aufgebraucht, werden die restlichen übersprungen. Ein Spieler wartet im Deferral-Bildschirm.
     */
    @Column(name = "connect_check_budget_ms", nullable = false)
    var connectCheckBudgetMs: Int = 6000,

    /** Tageslimit an Tokens; `0` = unbegrenzt. Überschritten ⇒ **fail-open**, nie Spieler blocken. */
    @Column(name = "daily_token_budget", nullable = false)
    var dailyTokenBudget: Int = 0,

    /**
     * Mindestabstand zwischen zwei Aufrufen an CheaterStats, in Millisekunden. `0` = keine Drossel.
     *
     * Die Bremse gegen **deren** Ratelimit, nicht gegen unsere Kosten — siehe
     * `CheaterStatsThrottle`. Steht in der Datenbank statt im Code, weil CheaterStats sein Limit
     * nicht dokumentiert: beobachtet wurden `retry_after_seconds` von 2 bis 37, ausgelöst durch
     * 15–34 Connects in einer Minute. Der richtige Wert lässt sich nur im Betrieb finden, und
     * dafür soll niemand deployen müssen.
     *
     * ⚠️ Der DB-Default (400, im Liquibase-Changelog) ist kein Beiwerk: `0` heißt „keine Drossel".
     */
    @Column(name = "min_request_interval_ms", nullable = false)
    var minRequestIntervalMs: Int = 400,

    /**
     * Wie lange ein Ergebnis beim Connect wiederverwendet wird, in Minuten. `0` = aus.
     *
     * Betrifft **nur** die Stufe „Automatisch beim Verbinden": Wer innerhalb dieser Zeit erneut
     * verbindet, wird nicht noch einmal abgefragt. Auf Prod verbinden einzelne Spieler 52-mal in
     * sieben Tagen, mehrfach auch innerhalb weniger Minuten — jeder dieser Reconnects kostete
     * bisher einen vollen Abruf und drückte in der Neustart-Welle gegen das Ratelimit.
     *
     * ⚠️ Übersprungen heißt **nicht** ungeprüft: Ein Sicherheitsbann aus der vorherigen Prüfung
     * greift weiter (`hasActiveSecurityBan`). Es fehlen nur frische Daten für die Dauer des
     * Fensters — deshalb bewusst klein gehalten.
     *
     * DB-Default 10 im Liquibase-Changelog, aus demselben Grund wie bei [minRequestIntervalMs].
     */
    @Column(name = "recheck_cooldown_minutes", nullable = false)
    var recheckCooldownMinutes: Int = 10,

    /** Unter diesem Restkontingent laufen nur noch manuelle Prüfungen. */
    @Column(name = "reserve_tokens", nullable = false)
    var reserveTokens: Int = 500,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "ban_trigger_mode", nullable = false)
    var banTriggerMode: CheaterStatsBanTriggerMode = CheaterStatsBanTriggerMode.ANY_SIGNAL,

    /** Nur bei [CheaterStatsBanTriggerMode.MIN_SIGNAL_COUNT] wirksam. */
    @Column(name = "min_signal_count", nullable = false)
    var minSignalCount: Int = 1,

    @ElementCollection(fetch = FetchType.EAGER)
    var ignoredServerIds: MutableSet<String> = mutableSetOf(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
