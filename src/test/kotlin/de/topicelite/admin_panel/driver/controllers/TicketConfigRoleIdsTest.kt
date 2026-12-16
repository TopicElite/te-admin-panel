package de.topicelite.admin_panel.driver.controllers

import net.dv8tion.jda.api.entities.Role
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals

class TicketConfigRoleIdsTest {

    private fun role(id: Long, public: Boolean = false): Role = mock(Role::class.java).also {
        `when`(it.idLong).thenReturn(id)
        `when`(it.isPublicRole).thenReturn(public)
    }

    private val guildRoles = mapOf(1L to role(1), 2L to role(2), GUILD_ID to role(GUILD_ID, public = true))

    @Test
    fun `only roles of the guild are kept`() {
        assertEquals(setOf(1L, 2L), TicketConfigController.existingRoleIds(listOf(1L, 2L, 99L)) { guildRoles[it] })
    }

    @Test
    fun `the public role never grants access to tickets`() {
        assertEquals(setOf(1L), TicketConfigController.existingRoleIds(listOf(GUILD_ID, 1L)) { guildRoles[it] })
        assertEquals(emptySet<Long>(),TicketConfigController.existingRoleIds(listOf(GUILD_ID)) { guildRoles[it] })
    }

    private companion object {
        const val GUILD_ID = 500L
    }
}
