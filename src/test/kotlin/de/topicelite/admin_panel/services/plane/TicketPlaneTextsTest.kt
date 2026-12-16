package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.listeners.TicketPlaneListener
import de.topicelite.admin_panel.discord.services.TicketCommandModals
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.entities.PlaneTicketReplyKind
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reine Logik der Ticket-Übergabe an Plane: Texte an den Spieler, Beschreibung, IDs, Vorbelegung. */
class TicketPlaneTextsTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    private val allTexts = PlaneTicketReplyKind.entries.flatMap { kind ->
        listOf(true, false).map { open -> TicketPlaneService.proposalText(bot, kind, LocalTime.of(17, 2), open) }
    } + de.topicelite.admin_panel.discord.templates.DiscordMessageKind.PLANE_HANDOVER.defaults(de.topicelite.admin_panel.i18n.PanelLanguage.GERMAN).description

    @Test
    fun `Texte an den Spieler in Ich-Form ohne wir und Ausrufezeichen`() {
        allTexts.forEach { text ->
            assertFalse(text.contains('!'), text)
            assertFalse(Regex("\\b(wir|uns|unser)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text), text)
        }
        assertTrue(TicketPlaneService.proposalText(bot, PlaneTicketReplyKind.DEPLOYED, null, true).startsWith("Ich "))
    }

    @Test
    fun `Live nennt die Uhrzeit und je nach Kanal den Rueckweg`() {
        val open = TicketPlaneService.proposalText(bot, PlaneTicketReplyKind.LIVE, LocalTime.of(17, 2), channelOpen = true)
        assertTrue(open.contains("um 17:02 Uhr"), open)
        assertTrue(open.contains("melde dich gern hier"), open)
        val gone = TicketPlaneService.proposalText(bot, PlaneTicketReplyKind.LIVE, null, channelOpen = false)
        assertTrue(gone.startsWith("Die Änderung ist jetzt live."), gone)
        assertTrue(gone.contains("neues Ticket"), gone)
    }

    @Test
    fun `Ablehnung traegt den Platzhalter, damit sie nie ungeaendert rausgeht`() {
        val text = TicketPlaneService.proposalText(bot, PlaneTicketReplyKind.REJECTED, null, true)
        assertTrue(text.contains(TicketPlaneService.rejectPlaceholder(bot)))
    }

    @Test
    fun `Beschreibung ohne Spielerdaten, HTML escaped`() {
        val html = TicketPlaneService.buildDescription(
            bot = bot,
            summary = "Tür <b>klemmt</b>\nzweite Zeile",
            ticketNumber = 2872,
            categoryLabel = "Bug",
            openedAt = LocalDateTime.of(2026, 11, 15, 14, 0),
            panelUrl = "https://admin.example/tickets/2872",
            actorName = "TE | James",
        )
        assertTrue(html.contains("Tür &lt;b&gt;klemmt&lt;/b&gt;<br>zweite Zeile"), html)
        assertTrue(html.contains("Ticket #2872 (Bug) · geöffnet 15.11.2026"), html)
        assertTrue(html.contains("<a href=\"https://admin.example/tickets/2872\">Ticket im Panel</a>"), html)
        assertTrue(html.contains("Übergeben von TE | James"), html)
        val noLink = TicketPlaneService.buildDescription(bot, "", 1, "Bug", LocalDateTime.of(2026, 1, 1, 0, 0), null, "X")
        assertFalse(noLink.contains("Ticket im Panel"))
    }

    @Test
    fun `IDs zerlegen und Praefixe ueberschneiden sich nicht`() {
        assertEquals("sendclose" to 12L, TicketPlaneIds.parseReply("${TicketPlaneIds.REPLY_PREFIX}sendclose_12"))
        assertEquals("discard" to 3L, TicketPlaneIds.parseReply("${TicketPlaneIds.REPLY_PREFIX}discard_3"))
        assertNull(TicketPlaneIds.parseReply("${TicketPlaneIds.REPLY_PREFIX}loeschen_3"))
        assertNull(TicketPlaneIds.parseReply("${TicketPlaneIds.OPEN_PREFIX}123"))
        assertEquals(123L, TicketPlaneIds.suffixId("${TicketPlaneIds.OPEN_PREFIX}123", TicketPlaneIds.OPEN_PREFIX))
        assertNull(TicketPlaneIds.suffixId("${TicketPlaneIds.SUBMIT_PREFIX}123", TicketPlaneIds.OPEN_PREFIX))

        val ours = listOf(TicketPlaneIds.OPEN_PREFIX, TicketPlaneIds.SUBMIT_PREFIX, TicketPlaneIds.REPLY_PREFIX, TicketPlaneIds.EDIT_PREFIX)
        val others = listOf(TicketCommandModals.PREFIX, TicketCommandModals.APPEAL_PREFIX, "ticket_modal_", "ticket_create_",
            "ticket_close_channel_", "ticket_claim_channel_", "ticket_closerequest_", "ticket_reopen_channel_", "ticket_delete_channel_")
        ours.forEach { a ->
            (ours - a).forEach { b -> assertFalse(a.startsWith(b), "$a beginnt mit $b") }
            others.forEach { b -> assertFalse(a.startsWith(b) || b.startsWith(a), "$a kollidiert mit $b") }
        }
    }

    @Test
    fun `Vorbelegung aus den Formularantworten`() {
        val answers = listOf("Beschreibe den Fehler" to "Die Tür im PD klemmt\nseit gestern", "Nachstellen" to "", "Wo" to "Mission Row")
        assertEquals("Die Tür im PD klemmt", TicketPlaneListener.titleFrom(answers, "Fallback"))
        assertEquals("Fallback", TicketPlaneListener.titleFrom(emptyList(), "Fallback"))
        val long = TicketPlaneListener.titleFrom(listOf("x" to "a".repeat(300)), "F")
        assertEquals(200, long.length)
        val summary = TicketPlaneListener.summaryFrom(answers)
        assertEquals("Beschreibe den Fehler: Die Tür im PD klemmt\nseit gestern\nWo: Mission Row", summary)
        assertTrue(TicketPlaneListener.summaryFrom(listOf("x" to "a".repeat(5000))).length <= TicketPlaneListener.SUMMARY_MAX)
        assertEquals("Um was gehts? Test", TicketPlaneListener.summaryFrom(listOf("Um was gehts?" to "Test")))
    }

    @Test
    fun `Abschlussgrund An Entwicklung uebergeben nur mit Verknuepfung im Modal`() {
        val plane = TicketCommandModals.closeTypePlane(bot)
        assertEquals("An Entwicklung übergeben", plane)
        assertFalse(plane in TicketCommandModals.closeTypes(bot, withPlane = false))
        assertEquals(plane, TicketCommandModals.closeTypes(bot, withPlane = true)[1])
        assertEquals(plane, TicketCommandModals.resolveCloseReason(bot, plane, null).getOrThrow())
        TicketCommandModals.closeModal(bot, 1L, withPlane = true)
    }

    @Test
    fun `Offen fuer den Spieler`() {
        assertTrue(TicketPlaneService.isOpenForPlayer(TicketStatus.OPENED))
        assertTrue(TicketPlaneService.isOpenForPlayer(TicketStatus.CLOSEREQUEST))
        assertFalse(TicketPlaneService.isOpenForPlayer(TicketStatus.CLOSED))
        assertFalse(TicketPlaneService.isOpenForPlayer(TicketStatus.DELETED))
    }
}
