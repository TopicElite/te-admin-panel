package de.topicelite.admin_panel.services.security

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Die **ausgehende** Bremse vor CheaterStats: ein Sendetakt für alle Aufrufe des Panels. Nicht zu
 * verwechseln mit [CheaterStatsRateLimiter], der Klicks im Panel bremst.
 *
 * Connects einer Neustart-Welle gingen sonst als Salve raus, CheaterStats antwortet mit 429, und
 * ein 429 ist fail-open — der Spieler kommt ungeprüft herein. Jeder Aufrufer reserviert deshalb
 * vorab einen Sendeplatz ([reserve]); ein echtes Ratelimit schiebt über [penalize] **alle**
 * folgenden Aufrufe nach hinten, so korrigiert sich der Takt ohne bekanntes Limit selbst. Der
 * Abstand kommt je Aufruf aus `CheaterStatsConfig.minRequestIntervalMs`, weil das echte Limit
 * unbekannt ist.
 *
 * In-Memory, also je laufender Instanz.
 */
@Component
class CheaterStatsThrottle {

    private val logger = LoggerFactory.getLogger(CheaterStatsThrottle::class.java)

    private val lock = Any()

    /**
     * Frühester Zeitpunkt für den nächsten Aufruf. ⚠️ `nanoTime`, nicht Wanduhrzeit: ein
     * NTP-Sprung höbe sonst den Takt auf oder ließe alle Wartenden auf einmal durch.
     */
    private var nextSlotAtNanos: Long = 0L

    /**
     * @param maxWaitMs Wie lange der Aufrufer höchstens warten kann; im Connect-Pfad steht so lange
     *   ein Spieler im Verbindungsbildschirm.
     * @return Wartezeit in Millisekunden bis zum reservierten Platz, oder `null`, wenn der
     *   nächste Platz weiter entfernt liegt als [maxWaitMs]. **Bei `null` wird kein Platz
     *   verbraucht** — der Aufrufer soll dann gar nicht erst senden, statt in ein 429 zu laufen.
     */
    fun reserve(minIntervalMs: Long, maxWaitMs: Long): Long? = synchronized(lock) {
        val now = System.nanoTime()
        val slot = maxOf(now, nextSlotAtNanos)
        val waitMs = (slot - now) / 1_000_000
        if (waitMs > maxWaitMs) return null

        nextSlotAtNanos = slot + minIntervalMs.coerceAtLeast(0) * 1_000_000
        waitMs
    }

    /** Nach einem echten Ratelimit: sonst rennen die parallelen Connects weiter hinein und verlängern die Strafe. */
    fun penalize(seconds: Long) = synchronized(lock) {
        val until = System.nanoTime() + seconds.coerceAtLeast(0) * 1_000_000_000
        if (until > nextSlotAtNanos) {
            nextSlotAtNanos = until
            logger.warn("CheaterStats: rate limit — next call in {} s at the earliest", seconds)
        }
    }

    /** Wie lange der nächste Aufruf gerade warten müsste. Für Diagnose und Tests. */
    fun currentWaitMs(): Long = synchronized(lock) {
        ((nextSlotAtNanos - System.nanoTime()) / 1_000_000).coerceAtLeast(0)
    }
}
