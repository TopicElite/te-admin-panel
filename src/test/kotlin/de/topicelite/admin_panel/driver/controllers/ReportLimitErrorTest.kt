package de.topicelite.admin_panel.driver.controllers

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReportLimitErrorTest {

    private fun check(radius: Int = 30, maxPlayers: Int = 15, cooldown: Int = 10, hourly: Int = 10, retention: Int = 90) =
        TicketSystemConfigController.reportLimitError(radius, maxPlayers, cooldown, hourly, retention)

    @Test
    fun `the form defaults and the bounds are accepted`() {
        assertNull(check())
        assertNull(check(radius = 5, maxPlayers = 1, cooldown = 0, hourly = 1, retention = 1))
        assertNull(check(radius = 100, maxPlayers = 25, cooldown = 1440, hourly = 100, retention = 3650))
    }

    @Test
    fun `each limit has its own message`() {
        assertEquals("discord-admin.ticket.error.radius", check(radius = 4))
        assertEquals("discord-admin.ticket.error.max-players", check(maxPlayers = 26))
        assertEquals("discord-admin.ticket.error.cooldown", check(cooldown = -1))
        assertEquals("discord-admin.ticket.error.hourly", check(hourly = 0))
        assertEquals("discord-admin.ticket.error.retention", check(retention = 3651))
    }

    @Test
    fun `the first broken limit wins`() {
        assertEquals("discord-admin.ticket.error.radius", check(radius = 0, retention = 0))
    }
}
