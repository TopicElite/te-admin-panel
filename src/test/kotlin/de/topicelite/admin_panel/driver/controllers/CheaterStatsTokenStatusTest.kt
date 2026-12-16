package de.topicelite.admin_panel.driver.controllers

import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals

class CheaterStatsTokenStatusTest {

    private val now = LocalDateTime.of(2026, 12, 9, 12, 0)

    @Test
    fun `no expiry date is not set`() {
        assertEquals("NOT_SET", CheaterStatsConfigController.tokenStatus(null, now))
    }

    @Test
    fun `status follows the days left`() {
        assertEquals("EXPIRED", CheaterStatsConfigController.tokenStatus(now.minusDays(1), now))
        assertEquals("CRITICAL", CheaterStatsConfigController.tokenStatus(now.plusDays(3), now))
        assertEquals("WARNING", CheaterStatsConfigController.tokenStatus(now.plusDays(7), now))
        assertEquals("OK", CheaterStatsConfigController.tokenStatus(now.plusDays(8), now))
    }
}
