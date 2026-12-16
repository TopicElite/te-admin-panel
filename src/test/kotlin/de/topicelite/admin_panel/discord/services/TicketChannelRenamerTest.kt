package de.topicelite.admin_panel.discord.services

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TicketChannelRenamerTest {

    @Test
    fun `claimer suffix is the part after a team prefix, else the first five characters`() {
        assertEquals("Max", TicketChannelRenamer.claimerSuffix("TE | Max "))
        assertEquals("Maxim", TicketChannelRenamer.claimerSuffix("Maximilian"))
    }

    @Test
    fun `channel name keeps only allowed characters of the suffix`() {
        assertEquals("ticket-0042-max-mü", TicketChannelRenamer.nameWithSuffix("ticket-0042", "Max  Mü!"))
        assertNull(TicketChannelRenamer.nameWithSuffix("ticket-0042", "!!!"))
    }

    @Test
    fun `channel name is cut to discord's length`() {
        val name = TicketChannelRenamer.nameWithSuffix("ticket-0042", "x".repeat(200))!!
        assertEquals(TicketCommandModals.CHANNEL_NAME_MAX, name.length)
    }
}
