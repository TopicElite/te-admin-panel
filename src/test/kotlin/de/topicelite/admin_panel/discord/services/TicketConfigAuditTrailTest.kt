package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every change of the ticket configuration writes one line of kind TICKETS with only the changed fields. */
class TicketConfigAuditTrailTest {

    private val repository: PanelAuditEntryRepository = mock(PanelAuditEntryRepository::class.java)
    private val trail = TicketConfigAuditTrail(repository)
    private val editor = WebUser(user = User(username = "Lead", discordIdLong = 100L))

    private fun entries(): List<PanelAuditEntry> {
        val captor = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(repository, atLeast(1)).save(captor.capture())
        return captor.allValues
    }

    private fun line(entry: PanelAuditEntry) = listOf(entry.subject, entry.oldValue, entry.newValue)

    @Test
    fun `system settings - only the changed fields, cleared values stay visible`() {
        val config = TicketSystemConfig(ticketChannelId = 111L, embedTitle = "Tickets", embedDescription = "Pick one")
        val before = TicketConfigAuditTrail.configSnapshot(config)
        config.ticketChannelId = 0L
        config.embedTitle = ""
        trail.configSaved(before, config, editor)

        assertEquals(listOf(listOf("config", "ticketChannelId: 111\nembedTitle: Tickets", "ticketChannelId: 0\nembedTitle: ")), entries().map(::line))
        assertTrue(entries().all { it.kind == AuditKind.TICKETS && it.changedBy == "Lead (100)" })
    }

    @Test
    fun `saving without a change writes nothing`() {
        val config = TicketSystemConfig(embedTitle = "Tickets", embedDescription = "")
        trail.configSaved(TicketConfigAuditTrail.configSnapshot(config), config, editor)
        trail.reportsSaved(TicketConfigAuditTrail.reportSnapshot(config), config, editor)

        verifyNoInteractions(repository)
    }

    @Test
    fun `categories, roles, fields and the message`() {
        val category = TicketCategory(label = "Support", name = "support", discordCategoryId = 5L, id = 7L)
        trail.categoryCreated(category, editor)
        val before = TicketConfigAuditTrail.categorySnapshot(category)
        category.label = "Help"
        trail.categorySaved(before, category, editor)
        trail.roleAdded(7L, 42L, editor)
        trail.roleRemoved(7L, 42L, editor)
        val field = TicketModalFieldInput("Age", "", true, ModalFieldStyle.SHORT, 0)
        trail.fieldAdded(7L, TicketConfigAuditTrail.fieldSnapshot(field), editor)
        trail.fieldDeleted(7L, 9L, TicketConfigAuditTrail.fieldSnapshot(field), editor)
        trail.messageWritten(PanelMessageResult.SENT, 111L, 222L, 333L, editor)
        trail.categoryDeleted(category, editor)

        val lines = entries().map(::line)
        assertEquals("category:7", lines[0][0])
        assertEquals(null, lines[0][1])
        assertTrue(lines[0][2]!!.startsWith("label: Support\n"))
        assertEquals(listOf("category:7", "label: Support", "label: Help"), lines[1])
        assertEquals(listOf("category:7:roles", null, "42"), lines[2])
        assertEquals(listOf("category:7:roles", "42", null), lines[3])
        assertEquals("category:7:field", lines[4][0])
        assertEquals("category:7:field:9", lines[5][0])
        assertEquals(listOf("message", "message: 222", "result: SENT\nchannel: 111\nmessage: 333"), lines[6])
        assertEquals(listOf("category:7", lines[7][1], null), lines[7])
        assertTrue(lines[7][1]!!.startsWith("label: Help\n"))
    }
}
