package de.topicelite.admin_panel.services.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The send rate towards CheaterStats.
 *
 * Both kinds of error cost something: a throttle that brakes too little lets the connects of a
 * restart wave run into a 429, and since a rate limit has `allowsFallback = false`, the players
 * then come in **unchecked**. One that brakes too much keeps them on the connecting screen for too
 * long or skips them entirely.
 *
 * So the three properties this depends on are pinned: the gap grows with every reservation, a
 * refused reservation uses **no** slot, and the penalty from `retry_after_seconds` applies to all.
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
        // No exact values: real time passes between the reservations.
        assertTrue(second in 300L..400L, "zweiter Platz liegt rund 400 ms spaeter, war $second")
        assertTrue(third in 700L..800L, "dritter Platz liegt rund 800 ms spaeter, war $third")
    }

    @Test
    fun `eine abgelehnte Reservierung verbraucht keinen Platz`() {
        val throttle = CheaterStatsThrottle()
        throttle.reserve(minIntervalMs = 1_000, maxWaitMs = 5_000)

        // Wait would be ~1000 ms, 100 are allowed -> refused.
        assertNull(throttle.reserve(minIntervalMs = 1_000, maxWaitMs = 100))

        // Had the refusal moved the schedule, the next slot would be at ~2000 ms.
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
