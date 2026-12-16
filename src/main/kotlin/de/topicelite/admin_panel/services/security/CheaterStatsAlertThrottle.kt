package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Bremst die Discord-Meldungen zu CheaterStats-Fehlern.
 * - **Ein neues Fehlerbild meldet sofort.** Der Schlüssel ist `(Endpunkt, Fehlertyp)` — ein 401 auf
 *   `checkUser` unterdrückt keine Meldung über einen 500er auf `threadscore`.
 * - **Dasselbe Fehlerbild höchstens einmal je [interval]**, sonst spamt ein Ausfall den Kanal zu.
 *
 * In-Memory, also je laufender Instanz; nach einem Neustart meldet das erste Auftreten erneut (gewollt).
 */
@Component
class CheaterStatsAlertThrottle {

    private val interval: Duration = Duration.ofHours(1)

    private val lastAlert = ConcurrentHashMap<Pair<CheaterStatsEndpoint, CheaterStatsErrorType>, LocalDateTime>()
    private val down = ConcurrentHashMap<CheaterStatsEndpoint, Boolean>()

    /** Prüfen und vermerken in einem Schritt, damit zwei gleichzeitige Connects nicht beide posten. */
    fun shouldAlert(endpoint: CheaterStatsEndpoint, type: CheaterStatsErrorType): Boolean {
        val now = utcNow()
        val key = endpoint to type
        var allowed = false
        lastAlert.compute(key) { _, previous ->
            if (previous == null || Duration.between(previous, now) >= interval) {
                allowed = true
                now
            } else {
                previous
            }
        }
        if (allowed) down[endpoint] = true
        return allowed
    }

    /** `true` nur, wenn der Endpunkt vorher als gestört galt: die Entwarnung geht genau einmal raus. */
    fun markRecovered(endpoint: CheaterStatsEndpoint): Boolean {
        val wasDown = down.put(endpoint, false) == true
        if (wasDown) lastAlert.keys.removeIf { it.first == endpoint }
        return wasDown
    }

    fun isDown(endpoint: CheaterStatsEndpoint): Boolean = down[endpoint] == true
}
