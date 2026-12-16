package de.topicelite.admin_panel.time

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.scheduling.support.SimpleTriggerContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SystemTimeTest {

    @AfterEach
    fun reset() = SystemTime.use(SystemTime.UTC)

    private val berlin: ZoneId = ZoneId.of("Europe/Berlin")

    @Test
    fun `stored UTC values are shown in the system time zone`() {
        SystemTime.use(berlin)
        val utc = LocalDateTime.of(2026, 12, 8, 9, 30)
        assertEquals(LocalDateTime.of(2026, 12, 8, 10, 30), SystemTime.toLocal(utc))
        assertEquals(utc, SystemTime.toUtc(LocalDateTime.of(2026, 12, 8, 10, 30)))
        assertEquals("08.12.2026 10:30", SystemTime.display(utc))
    }

    @Test
    fun `day boundaries are days of the system time zone`() {
        SystemTime.use(berlin)
        assertEquals(LocalDateTime.of(2026, 12, 7, 23, 0), SystemTime.startOfDayUtc(LocalDate.of(2026, 12, 8)))
        assertEquals(LocalDateTime.of(2026, 7, 7, 22, 0), SystemTime.startOfDayUtc(LocalDate.of(2026, 7, 8)))
        assertEquals(LocalDate.of(2026, 12, 9), SystemTime.dateOf(LocalDateTime.of(2026, 12, 8, 23, 30)))
    }

    @Test
    fun `game database times are converted at the border`() {
        val wall = LocalDateTime.of(2026, 12, 8, 10, 0)
        assertEquals(LocalDateTime.of(2026, 12, 8, 9, 0), SystemTime.fromZone(wall, berlin))
        assertEquals(wall, SystemTime.toZone(LocalDateTime.of(2026, 12, 8, 9, 0), berlin))
    }

    @Test
    fun `templates format points in time and leave dates alone`() {
        SystemTime.use(berlin)
        val times = PanelTimes(Locale.GERMAN)
        assertEquals("08.12.2026 10:30", times.format(LocalDateTime.of(2026, 12, 8, 9, 30), "dd.MM.yyyy HH:mm"))
        assertEquals("08.12.2026 10:30", times.format(Instant.parse("2026-12-08T09:30:00Z"), "dd.MM.yyyy HH:mm"))
        assertEquals("08.12.2026", times.format(LocalDate.of(2026, 12, 8), "dd.MM.yyyy"))
        assertEquals("2026-12-08T10:30", times.input(LocalDateTime.of(2026, 12, 8, 9, 30)))
        assertEquals("2026-12-08T09:30:00Z", times.iso(LocalDateTime.of(2026, 12, 8, 9, 30)))
        assertNull(times.format(null, "dd.MM.yyyy"))
    }

    @Test
    fun `cron jobs run in the system time zone`() {
        val trigger = SystemZoneCronTrigger("0 0 4 * * *")
        val context = SimpleTriggerContext(Clock.fixed(Instant.parse("2026-12-08T00:00:00Z"), SystemTime.UTC))
        assertEquals(Instant.parse("2026-12-08T04:00:00Z"), trigger.nextExecution(context))
        SystemTime.use(berlin)
        assertEquals(Instant.parse("2026-12-08T03:00:00Z"), trigger.nextExecution(context))
    }

    @Test
    fun `json times without offset are wall clock of the system time zone`() {
        SystemTime.use(berlin)
        assertEquals(LocalDateTime.of(2026, 12, 8, 9, 30), PanelTimeJackson.parse("2026-12-08T10:30"))
        assertEquals(LocalDateTime.of(2026, 12, 8, 9, 30), PanelTimeJackson.parse("2026-12-08T09:30:00Z"))
        assertEquals(LocalDateTime.of(2026, 12, 8, 9, 30), PanelTimeJackson.parse("2026-12-08T11:30:00+02:00"))
        assertNull(PanelTimeJackson.parse(" "))
    }
}
