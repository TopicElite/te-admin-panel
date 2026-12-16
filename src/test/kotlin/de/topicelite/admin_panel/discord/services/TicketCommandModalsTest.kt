package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reine Logik der Ticket-Button-Modals (Paket 8/10) und der Voice-Support-Doku (Paket 3): IDs
 * zerlegen, Eingaben prüfen, Modals bauen (JDA-Builder prüfen Discords Grenzen beim `build()` —
 * wirft hier nichts, lehnt auch Discord das Modal nicht wegen Länge/Anzahl ab). Ohne Spring/Discord.
 */
class TicketCommandModalsTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    @Test
    fun `Praefixe ueberschneiden sich nicht`() {
        val prefixes = listOf(
            TicketCommandModals.PREFIX, TicketCommandModals.APPEAL_PREFIX, "ticket_modal_", VoiceSupportDocService.PREFIX,
        )
        prefixes.forEach { a ->
            prefixes.filter { it != a }.forEach { b -> assertTrue(!a.startsWith(b), "$a beginnt mit $b") }
        }
        assertNull(TicketCommandModals.parseAppealId("ticket_modal_123"))
        assertNull(TicketCommandModals.parseModalId(TicketCommandModals.appealId(DiscordId(123))))
    }

    @Test
    fun `Einspruchs-ID hin und zurueck`() {
        val id = TicketCommandModals.appealId(DiscordId(123456789012345678L))
        assertEquals(DiscordId(123456789012345678L), TicketCommandModals.parseAppealId(id))
        assertTrue(id.length <= 100)
        assertNull(TicketCommandModals.parseAppealId("ticket_appeal_abc"))
    }

    @Test
    fun `Modal-ID der Schliessanfrage-Ablehnung`() {
        val id = TicketCommandModals.modalId("closereject", 987654321098765432L)
        assertEquals("closereject" to 987654321098765432L, TicketCommandModals.parseModalId(id))
    }

    @Test
    fun `Abschlussgrund`() {
        assertEquals("Gelöst", TicketCommandModals.resolveCloseReason(bot, "Gelöst", null).getOrThrow())
        assertEquals("Duplikat — siehe #12", TicketCommandModals.resolveCloseReason(bot, "Duplikat", "siehe #12").getOrThrow())
        assertTrue(TicketCommandModals.resolveCloseReason(bot, null, "x").isFailure)
        assertTrue(TicketCommandModals.resolveCloseReason(bot, "Erfunden", null).isFailure)
        assertTrue(TicketCommandModals.resolveCloseReason(bot, "Sonstiges", null).isFailure)
        val long = TicketCommandModals.resolveCloseReason(bot, "Sonstiges", "x".repeat(400)).getOrThrow()
        assertTrue(long.length <= TicketCommandModals.CLOSE_REASON_MAX)
    }

    @Test
    fun `Modals bauen ohne Fehler`() {
        val channelId = 123456789012345678L
        assertEquals(2, TicketCommandModals.closeModal(bot, channelId).components.size)
        assertEquals(2, TicketCommandModals.deleteModal(bot, channelId).components.size)
        assertEquals(1, TicketCommandModals.closeRejectModal(bot, channelId).components.size)
        assertEquals(2, TicketCommandModals.appealModal(bot, DiscordId(channelId)).components.size)
        assertEquals(2, TicketCommandModals.addModal(bot, channelId).components.size)
    }

    @Test
    fun `Voice-Doku-ID zerlegen`() {
        assertEquals(DiscordId(1) to 2L, VoiceSupportDocService.parseId("modal_documentation-1-2"))
        assertNull(VoiceSupportDocService.parseId("modal_documentation-1"))
        assertNull(VoiceSupportDocService.parseId("ticket_modal_1"))
    }

    @Test
    fun `Voice-Doku-Modal mit vorbelegten Spielern`() {
        val players = (1L..30L).toList() + 1L
        val modal = VoiceSupportDocService.buildModal("modal_documentation-1-2", players, bot)
        assertEquals(4, modal.components.size)
    }

    @Test
    fun `Voice-Doku pruefen und Notiztext`() {
        assertTrue(VoiceSupportDocService.resolve(null, "Gelöst", "lang genug hier", bot).isFailure)
        assertTrue(VoiceSupportDocService.resolve("Bug", "Unbekannt", "lang genug hier", bot).isFailure)
        assertTrue(VoiceSupportDocService.resolve("Bug", "Gelöst", "kurz", bot).isFailure)
        val doc = VoiceSupportDocService.resolve("Bug", "Gelöst", "Spieler steckte fest, teleportiert", bot).getOrThrow()
        val text = VoiceSupportDocService.noteText(doc, listOf("A", "B"), listOf("Sup"))
        assertEquals(
            "Support Gespräch:\nAnliegen: Bug\nErgebnis: Gelöst\nDetails: Spieler steckte fest, teleportiert" +
                "\nBeteiligte Spieler: A, B\nWeitere Supporter: Sup",
            text,
        )
        assertNotNull(VoiceSupportDocService.noteText(doc, listOf("A"), emptyList()).takeIf { "Beteiligte" !in it })
    }
}
