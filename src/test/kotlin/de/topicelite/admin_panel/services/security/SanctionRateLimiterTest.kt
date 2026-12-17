package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.exceptions.SanctionRateLimitExceededException
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * The limiter is the only brake against accidental floods of sanctions (double click, hanging
 * form). Limit: 5 sanctions per 60 s and user, in memory.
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
        // User 2 may still act; otherwise a single admin would block the whole team.
        repeat(5) { limiter.checkAndRecord(2L) }
        assertFailsWith<SanctionRateLimitExceededException> { limiter.checkAndRecord(2L) }
    }
}
