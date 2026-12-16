package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.dataimport.TxAdminAdminRepository
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.models.DiscordMemberDto
import de.topicelite.admin_panel.repositories.UserRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.context.ApplicationEventPublisher
import java.util.Optional
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The member sync never creates bots; rows from earlier runs stay and only get the mark. */
class UserServiceBotTest {

    private val users = mock(UserRepository::class.java)
    private val discordUsers = mock(DiscordUserService::class.java)
    private val service = UserService(
        users,
        mock(TxAdminAdminRepository::class.java),
        discordUsers,
        mock(ApplicationEventPublisher::class.java),
        mock(NotificationService::class.java),
        mock(DiscordBindingService::class.java),
    )
    private val saved = mutableListOf<User>()

    init {
        `when`(users.save(any(User::class.java))).thenAnswer { call -> call.getArgument<User>(0).also { saved += it } }
    }

    private fun member(id: Long, bot: Boolean) = DiscordMemberDto(id, "Member $id", "name$id", onServer = true, bot = bot)

    @Test
    fun `an unknown bot is not created`() {
        `when`(users.findByDiscordIdLong(7)).thenReturn(Optional.empty())

        service.initCheckUserByMemberDto(member(7, bot = true))

        verify(users, never()).save(any(User::class.java))
        verify(users, never()).existsByDiscordIdLong(7)
    }

    @Test
    fun `a bot from an earlier run stays and gets the mark once`() {
        val old = User(username = "Bot", discordIdLong = 7, id = 3)
        `when`(users.findByDiscordIdLong(7)).thenReturn(Optional.of(old))

        service.initCheckUserByMemberDto(member(7, bot = true))
        assertEquals(listOf(old), saved)
        assertTrue(old.bot)

        service.initCheckUserByMemberDto(member(7, bot = true))
        assertEquals(1, saved.size, "already marked: nothing written")
    }

    @Test
    fun `the panel's own bot is created as author of automatic actions, marked as bot`() {
        `when`(discordUsers.getSelfMember()).thenReturn(member(9, bot = true))
        `when`(users.findByDiscordIdLong(9)).thenReturn(Optional.empty())

        val self = service.checkAndGetSelfUser()

        assertEquals(9, self?.discordIdLong)
        assertTrue(self!!.bot)
    }
}
