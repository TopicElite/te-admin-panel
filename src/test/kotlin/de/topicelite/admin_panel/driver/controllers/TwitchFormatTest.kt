package de.topicelite.admin_panel.driver.controllers

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class TwitchFormatTest {

    @Test
    fun `durations show hours and minutes without seconds`() {
        assertEquals("0m", TwitchFormat.duration(59))
        assertEquals("1m", TwitchFormat.duration(119))
        assertEquals("45m", TwitchFormat.duration(45 * 60L))
        assertEquals("12h 30m", TwitchFormat.duration(12 * 3600L + 30 * 60L))
        assertEquals("1h 0m", TwitchFormat.duration(3600))
    }

    private val today = LocalDate.of(2026, 12, 9) // a Wednesday
    private val thisMonday = LocalDate.of(2026, 12, 7)

    @Test
    fun `the week falls back to the current one`() {
        assertEquals(thisMonday, TwitchFormat.weekStart(null, today))
        assertEquals(thisMonday, TwitchFormat.weekStart("kein-datum", today))
    }

    @Test
    fun `any day selects the monday of its week`() {
        assertEquals(LocalDate.of(2026, 11, 30), TwitchFormat.weekStart("2026-12-03", today))
    }

    @Test
    fun `future weeks are capped at the current one`() {
        assertEquals(thisMonday, TwitchFormat.weekStart("2027-01-20", today))
    }
}
