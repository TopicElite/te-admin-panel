package de.topicelite.admin_panel.services.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Der Sendetakt vor CheaterStats.
 *
 * Beide Fehlrichtungen kosten etwas: bremst die Drossel zu wenig, laufen die Connects einer
 * Neustart-Welle weiter in ein 429 — und weil ein Ratelimit `allowsFallback = false` ist, kommen
 * die Spieler dann **ungeprueft** herein. Bremst sie zu viel, stehen sie unnoetig lange im
 * Verbindungsbildschirm oder werden ganz ausgelassen.
 *
 * Festgenagelt sind deshalb die drei Eigenschaften, an denen das haengt: der Abstand waechst mit
 * jedem Reservierer, eine abgelehnte Reservierung verbraucht **keinen** Platz, und die Strafe aus
 * `retry_after_seconds` gilt fuer alle.
 */
class CheaterStatsThrottleTest {

    @Test
    fun `der erste Aufruf wartet nicht`() {
        val throttle = CheaterStatsThrottle()

        assertEquals(0L, throttle.reserve(minIntervalMs = 400, maxWaitMs = 5_000))
    }

    @Test
    fun `jeder weitere Aufruf ruecht um den Mindestabstand nach hinten`() {
        val throttle = CheaterStatsThrottle()

        throttle.reserve(minIntervalMs = 400, maxWaitMs = 5_000)
        val second = throttle.reserve(minIntervalMs = 400, maxWaitMs = 5_000)
        val third = throttle.reserve(minIntervalMs = 400, maxWaitMs = 5_000)

        assertNotNull(second)
        assertNotNull(third)
        // Nicht auf exakte Werte pruefen: zwischen den Reservierungen vergeht echte Zeit.
        assertTrue(second in 300L..400L, "zweiter Platz liegt rund 400 ms spaeter, war $second")
        assertTrue(third in 700L..800L, "dritter Platz liegt rund 800 ms spaeter, war $third")
    }

    @Test
    fun `eine abgelehnte Reservierung verbraucht keinen Platz`() {
        val throttle = CheaterStatsThrottle()
        throttle.reserve(minIntervalMs = 1_000, maxWaitMs = 5_000)

        // Wartezeit waere ~1000 ms, erlaubt sind 100 -> abgelehnt.
        assertNull(throttle.reserve(minIntervalMs = 1_000, maxWaitMs = 100))

        // Haette die Ablehnung den Takt weitergeschoben, laege der naechste Platz bei ~2000 ms.
        val next = throttle.reserve(minIntervalMs = 1_000, maxWaitMs = 5_000)
        assertNotNull(next)
        assertTrue(
            next < 1_100L,
            "der abgelehnte Aufruf darf den Takt nicht weiterschieben, war $next",
        )
    }

    @Test
    fun `ein Ratelimit schiebt alle folgenden Aufrufe nach hinten`() {
        val throttle = CheaterStatsThrottle()

        throttle.penalize(seconds = 3)

        assertNull(
            throttle.reserve(minIntervalMs = 400, maxWaitMs = 1_000),
            "waehrend der Strafe wird gar nicht erst gesendet, statt in dasselbe 429 zu laufen",
        )
        val wait = throttle.currentWaitMs()
        assertTrue(wait in 2_500L..3_000L, "Strafe von 3 s steht, war $wait ms")
    }

    @Test
    fun `eine kuerzere Strafe verkuerzt eine laufende nicht`() {
        val throttle = CheaterStatsThrottle()

        throttle.penalize(seconds = 10)
        throttle.penalize(seconds = 1)

        assertTrue(
            throttle.currentWaitMs() > 5_000L,
            "die haertere Strafe gewinnt — sonst hebt ein paralleler Connect mit kleinerem " +
                "retry_after die Bremse vorzeitig auf",
        )
    }

    @Test
    fun `ohne Mindestabstand bremst nichts`() {
        val throttle = CheaterStatsThrottle()

        repeat(5) {
            assertEquals(
                0L,
                throttle.reserve(minIntervalMs = 0, maxWaitMs = 5_000),
                "0 heisst aus — dann verhaelt sich das Panel wie vor v1.57.1",
            )
        }
    }
}
