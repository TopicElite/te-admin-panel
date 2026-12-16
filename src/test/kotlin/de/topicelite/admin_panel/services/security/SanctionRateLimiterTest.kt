package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.exceptions.SanctionRateLimitExceededException
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * Der Limiter ist die einzige Bremse gegen versehentliche Sanktions-Fluten (Doppelklick,
 * haengendes Formular). Grenzwert: 5 Sanktionen je 60 s und User, in-memory.
 */
class SanctionRateLimiterTest {

    @Test
    fun `fuenf Sanktionen sind erlaubt`() {
        val limiter = SanctionRateLimiter()
        repeat(5) { limiter.checkAndRecord(42L) }
    }

    @Test
    fun `die sechste Sanktion wird abgelehnt`() {
        val limiter = SanctionRateLimiter()
        repeat(5) { limiter.checkAndRecord(42L) }
        assertFailsWith<SanctionRateLimitExceededException> { limiter.checkAndRecord(42L) }
    }

    @Test
    fun `das Limit gilt pro User, nicht global`() {
        val limiter = SanctionRateLimiter()
        repeat(5) { limiter.checkAndRecord(1L) }
        // User 2 darf weiterhin - sonst blockiert ein einzelner Admin das ganze Team.
        repeat(5) { limiter.checkAndRecord(2L) }
        assertFailsWith<SanctionRateLimitExceededException> { limiter.checkAndRecord(2L) }
    }
}
