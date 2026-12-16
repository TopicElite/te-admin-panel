package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.services.database.UserService
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class AccountPathsTest {

    private val userService = mock(UserService::class.java)

    @Test
    fun `an account id is read as is`() {
        assertEquals(DiscordId(123456789012345678L), accountOrNotFound(123456789012345678L))
    }

    @Test
    fun `a number that is no account id fails like an unknown player`() {
        assertFailsWith<UserNotFoundException> { accountOrNotFound(0) }
        assertFailsWith<UserNotFoundException> { accountOrNotFound(-5) }
    }

    @Test
    fun `find or create asks the service for an account id`() {
        val user = User(username = "Spieler", discordIdLong = 7L)
        `when`(userService.checkUserAndCreateByDiscordIdLong(DiscordId(7))).thenReturn(user)
        assertSame(user, userService.findOrCreateForPath(7))
    }

    @Test
    fun `find or create gives null for a number that is no account id, without a lookup`() {
        assertNull(userService.findOrCreateForPath(0))
        assertNull(userService.findOrCreateForPath(-1))
        verifyNoInteractions(userService)
    }
}
