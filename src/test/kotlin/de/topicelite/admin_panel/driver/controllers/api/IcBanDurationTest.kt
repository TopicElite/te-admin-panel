package de.topicelite.admin_panel.driver.controllers.api

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class IcBanDurationTest {

    @Test
    fun `no duration means a permanent ban`() {
        assertEquals(IcBanDuration.Permanent, IcBanDuration.parse(null))
    }

    @Test
    fun `a duration becomes a temporary ban ending after the given minutes`() {
        val parsed = assertIs<IcBanDuration.Temporary>(IcBanDuration.parse(90))
        val now = LocalDateTime.of(2026, 12, 3, 12, 0)
        assertEquals(LocalDateTime.of(2026, 12, 3, 13, 30), parsed.endTime(now))
    }

    @Test
    fun `zero, negative and absurd durations are rejected instead of banning permanently`() {
        assertIs<IcBanDuration.Invalid>(IcBanDuration.parse(0))
        assertIs<IcBanDuration.Invalid>(IcBanDuration.parse(-5))
        assertIs<IcBanDuration.Invalid>(IcBanDuration.parse(IcBanDuration.MAX_MINUTES + 1))
        assertIs<IcBanDuration.Temporary>(IcBanDuration.parse(IcBanDuration.MAX_MINUTES))
    }
}
