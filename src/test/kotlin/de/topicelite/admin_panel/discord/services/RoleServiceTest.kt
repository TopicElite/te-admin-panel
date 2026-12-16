package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.utils.concurrent.Task
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import de.topicelite.admin_panel.models.DiscordMemberDto
import kotlin.test.assertTrue

class RoleServiceTest {

    private val guild = mock(Guild::class.java)
    private val gateway = mock(DiscordGateway::class.java).also { `when`(it.requireGuild()).thenReturn(guild) }
    private val bindings = mock(DiscordBindingService::class.java)
    private val userService = mock(UserService::class.java)
    private val webUserService = mock(WebUserService::class.java)
    private val service = RoleService(userService, webUserService, gateway, bindings)

    private fun membersWithoutTeamRole() {
        @Suppress("UNCHECKED_CAST")
        val task = mock(Task::class.java) as Task<List<Member>>
        `when`(task.get()).thenReturn(emptyList())
        `when`(guild.loadMembers()).thenReturn(task)
    }

    @Test
    fun `nobody loses access while no team role is known`() {
        membersWithoutTeamRole()

        service.checkAllUsersAndRoles()
        service.resyncAfterBindingChange(setOf(RoleBindingPurpose.TEAM))

        verifyNoInteractions(webUserService)
    }

    private fun member(id: Long, bot: Boolean, roleIds: List<Long>): Member {
        val user = mock(User::class.java)
        `when`(user.name).thenReturn("name$id")
        `when`(user.isBot).thenReturn(bot)
        val roles = roleIds.map { roleId -> mock(Role::class.java).also { `when`(it.idLong).thenReturn(roleId) } }
        return mock(Member::class.java).also {
            `when`(it.idLong).thenReturn(id)
            `when`(it.effectiveName).thenReturn("Member $id")
            `when`(it.effectiveAvatarUrl).thenReturn("")
            `when`(it.user).thenReturn(user)
            `when`(it.roles).thenReturn(roles)
        }
    }

    @Test
    fun `bots are handed over marked and never count for the team`() {
        @Suppress("UNCHECKED_CAST")
        val task = mock(Task::class.java) as Task<List<Member>>
        // Built before stubbing the task: creating mocks inside `when(...)` leaves the stubbing unfinished
        val members = listOf(member(1, bot = false, listOf(5)), member(2, bot = true, listOf(5)))
        `when`(task.get()).thenReturn(members)
        `when`(guild.loadMembers()).thenReturn(task)
        `when`(bindings.isTeam(listOf(5L))).thenReturn(true)

        service.checkAllUsersAndRoles()

        // The user service gets the bot with its mark (it never creates it, only marks an older row)
        fun dto(id: Long, bot: Boolean) = DiscordMemberDto(id, "Member $id", "name$id", "", null, listOf(5L), onServer = true, bot = bot)
        verify(userService).initCheckUserByMemberDto(dto(1, bot = false))
        verify(userService).initCheckUserByMemberDto(dto(2, bot = true))
        verify(webUserService).syncWebUserActiveFlags(setOf(1L))
        verify(webUserService).blockFormerTeamMembers(setOf(1L))
    }

    @Test
    fun `whitelist role is left alone when this instance does not send`() {
        assertTrue(service.addWhitelistRoleToUser(DiscordId(1)))
        assertTrue(service.removeWhitelistRoleToUser(DiscordId(1)))

        verifyNoInteractions(bindings)
        verify(guild, never()).loadMembers()
    }

    @Test
    fun `whitelisting without a bound role only touches the panel`() {
        `when`(gateway.sendsToDiscord()).thenReturn(true)

        assertTrue(service.addWhitelistRoleToUser(DiscordId(1)))

        verify(bindings, never()).guildRole(RoleBindingPurpose.IC_WHITELIST)
    }
}
