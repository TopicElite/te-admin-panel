package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.enums.SupportRatingTag
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Erinnerungen (24 h, 48 h, 60 h) und Frist (72 h) der Bewertungs-Threads. Der Scheduler läuft nur
 * auf Prod und ist dort nicht testbar, ohne drei Tage zu warten — die Rechnung steht deshalb hier.
 */
class SupportRatingServiceTest {

    private val created: LocalDateTime = LocalDateTime.of(2026, 10, 5, 12, 0)

    @Test
    fun `vor 24 Stunden ist keine Erinnerung faellig`() {
        assertNull(SupportRatingService.dueReminderStage(created, 0, created.plusHours(23).plusMinutes(59)))
    }

    @Test
    fun `nach 24, 48 und 60 Stunden ist jeweils die naechste Stufe faellig`() {
        assertEquals(1, SupportRatingService.dueReminderStage(created, 0, created.plusHours(24)))
        assertEquals(2, SupportRatingService.dueReminderStage(created, 1, created.plusHours(48)))
        assertEquals(3, SupportRatingService.dueReminderStage(created, 2, created.plusHours(60)))
    }

    @Test
    fun `eine bereits verschickte Stufe wird nicht wiederholt`() {
        assertNull(SupportRatingService.dueReminderStage(created, 1, created.plusHours(30)))
        assertNull(SupportRatingService.dueReminderStage(created, 3, created.plusHours(71)))
    }

    @Test
    fun `nach einem Ausfall wird nur die juengste Stufe nachgeholt`() {
        // Zwei Erinnerungen verpasst: es kommt genau eine, und zwar Stufe 2 — nicht 1 und dann 2.
        assertEquals(2, SupportRatingService.dueReminderStage(created, 0, created.plusHours(50)))
    }

    @Test
    fun `die Frist laeuft genau nach 72 Stunden ab`() {
        assertFalse(SupportRatingService.isExpired(created, created.plusHours(72).minusSeconds(1)))
        assertTrue(SupportRatingService.isExpired(created, created.plusHours(72)))
    }

    @Test
    fun `a different deadline moves the reminders and the end along`() {
        assertEquals(listOf(24L, 48L, 60L), SupportRatingService.reminderHours(72))
        assertEquals(listOf(8L, 16L, 20L), SupportRatingService.reminderHours(24))
        assertNull(SupportRatingService.dueReminderStage(created, 0, created.plusHours(7), expiryHours = 24))
        assertEquals(1, SupportRatingService.dueReminderStage(created, 0, created.plusHours(8), expiryHours = 24))
        assertEquals(3, SupportRatingService.dueReminderStage(created, 2, created.plusHours(20), expiryHours = 24))
        assertFalse(SupportRatingService.isExpired(created, created.plusHours(24).minusSeconds(1), expiryHours = 24))
        assertTrue(SupportRatingService.isExpired(created, created.plusHours(24), expiryHours = 24))
    }

    @Test
    fun `Stichworte werden sortiert und ohne Doppelte gespeichert und Unbekanntes faellt beim Lesen weg`() {
        val joined = SupportRatingTag.join(listOf(SupportRatingTag.LONG_WAIT, SupportRatingTag.FRIENDLY, SupportRatingTag.LONG_WAIT))
        assertEquals("FRIENDLY,LONG_WAIT", joined)
        assertEquals(listOf(SupportRatingTag.FRIENDLY, SupportRatingTag.LONG_WAIT), SupportRatingTag.parse("FRIENDLY, REMOVED ,LONG_WAIT"))
        assertEquals(emptyList(), SupportRatingTag.parse(null))
        assertEquals(emptyList(), SupportRatingTag.parse(""))
    }

    @Test
    fun `hoechstens zehn Stichworte - Discord-Grenze der CheckboxGroup`() {
        assertTrue(SupportRatingTag.entries.size <= 10)
    }
}
