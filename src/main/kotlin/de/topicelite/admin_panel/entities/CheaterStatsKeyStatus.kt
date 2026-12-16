package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.*
import java.time.LocalDateTime

/**
 * Spiegel von `GET /v2/apikeystats` — was CheaterStats über unseren Schlüssel weiß.
 * Genau eine Zeile (Muster wie [CheaterStatsConfig]).
 *
 * Der Endpunkt kostet **0 Tokens**, deshalb darf er häufig laufen (alle 15 Minuten). Er ist die
 * einzige verlässliche Quelle für „wie viel ist noch übrig" — unsere eigene Zählung in
 * [CheaterStatsUsageDaily] kennt nur, was **dieses Panel** verbraucht hat.
 *
 * > **Die Differenz ist die eigentliche Information.** Laufen [tokensUsed] und unsere eigene
 * > Summe auseinander, benutzt noch jemand denselben Schlüssel — oder die Preisliste im Enum
 * > stimmt nicht mehr. Beides sieht man nur, wenn man beide Zahlen nebeneinander hat; deshalb
 * > zeigt die Verbrauchsseite sie zusammen.
 */
@Entity
@Table(name = "cheater_stats_key_status")
class CheaterStatsKeyStatus(

    @Column(name = "plan_name", length = 100)
    var planName: String? = null,

    /** z. B. `monthly` — bestimmt, worauf sich [tokensResetAt] bezieht. */
    @Column(name = "token_mode", length = 50)
    var tokenMode: String? = null,

    @Column(name = "tokens_used")
    var tokensUsed: Int? = null,

    @Column(name = "tokens_limit")
    var tokensLimit: Int? = null,

    @Column(name = "tokens_remaining")
    var tokensRemaining: Int? = null,

    @Column(name = "usage_percent")
    var usagePercent: Double? = null,

    @Column(name = "tokens_reset_at")
    var tokensResetAt: LocalDateTime? = null,

    @Column(name = "plan_expires_at")
    var planExpiresAt: LocalDateTime? = null,

    /** Kann `null` sein — nicht jeder Schlüssel hat ein eigenes Ablaufdatum. */
    @Column(name = "key_expires_at")
    var keyExpiresAt: LocalDateTime? = null,

    /** Wann wir zuletzt erfolgreich abgerufen haben. Alte Werte sind sonst nicht erkennbar. */
    @Column(name = "fetched_at")
    var fetchedAt: LocalDateTime? = null,

    /** Letzter Fehlschlag beim Abruf — die Karte weist dann auf veraltete Zahlen hin. */
    @Column(name = "last_error", length = 500)
    var lastError: String? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /**
     * Effektives Ablaufdatum des Zugangs: das des Schlüssels, sonst das des Plans.
     * Ersetzt das von Hand gepflegte `CheaterStatsConfig.tokenExpiresAt` als Quelle — ein
     * Handeintrag driftet zwangsläufig von der Realität weg.
     */
    val effectiveExpiry: LocalDateTime? get() = keyExpiresAt ?: planExpiresAt

    /** Zahlen älter als 2 Stunden gelten als veraltet (Scheduler läuft alle 15 min). */
    val isStale: Boolean
        get() = fetchedAt?.isBefore(utcNow().minusHours(2)) ?: true

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsKeyStatus) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
