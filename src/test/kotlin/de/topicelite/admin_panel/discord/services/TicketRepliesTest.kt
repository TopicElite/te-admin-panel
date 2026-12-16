package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TicketRepliesTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    @Test
    fun `rename notice only with a delay`() {
        assertEquals("Ticket geclaimed.", TicketReplies.withRenameNotice(bot, "Ticket geclaimed.", null))
        assertEquals(
            "Ticket freigegeben. ⏳ Channel wird in ~42s umbenannt (Discord Rate Limit).",
            TicketReplies.withRenameNotice(bot, "Ticket freigegeben.", 42),
        )
    }

    @Test
    fun `result text names done and skipped entries`() {
        assertEquals("<@1> wurde hinzugefügt.", TicketReplies.resultText(bot, listOf("<@1>"), emptyList(), added = true))
        assertEquals(
            "<@1>, <@2> wurden entfernt.\nNicht gefunden (nicht mehr auf dem Server?): <@&3>",
            TicketReplies.resultText(bot, listOf("<@1>", "<@2>"), listOf("<@&3>"), added = false),
        )
    }

    @Test
    fun `channel name keeps only lowercase letters, digits and dashes`() {
        assertEquals("ticket-0042-rückerstattung", TicketReplies.channelName("Ticket 0042 Rückerstattung!"))
        assertEquals("", TicketReplies.channelName("!!!"))
        assertEquals(TicketCommandModals.CHANNEL_NAME_MAX, TicketReplies.channelName("a".repeat(150)).length)
    }

    @Test
    fun `input echo cannot close the code block`() {
        val text = TicketReplies.withInput(bot, "Fehler.", "a```b")
        assertTrue(text.startsWith("Fehler.\n\nDein Text zum Kopieren:\n```\n"))
        assertTrue("a'''b" in text)
    }

    @Test
    fun `ticket numbers are padded to four digits`() {
        assertEquals("0042", TicketService.paddedNumber(42))
        assertEquals("12345", TicketService.paddedNumber(12345))
    }
}
