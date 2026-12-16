package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.enums.DiscordEventType
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordLogService
import de.topicelite.admin_panel.discord.services.DiscordWelcomeService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.security.SecurityCheckReason
import de.topicelite.admin_panel.services.security.SecurityCheckResult
import de.topicelite.admin_panel.services.security.SecurityCheckService
import de.topicelite.admin_panel.settings.TestSettings
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.concurrent.TimeUnit

/** Owner switch "Discord ban for too young accounts" when someone joins the Discord server. */
class MembershipListenerAccountAgeTest {

    private val userService = mock(UserService::class.java)
    private val securityCheckService = mock(SecurityCheckService::class.java)
    private val gateway = mock(DiscordGateway::class.java)
    private val welcome = mock(DiscordWelcomeService::class.java)
    private val discordLog = mock(DiscordLogService::class.java)
    private val listener = MembershipListener(userService, securityCheckService, gateway, welcome, discordLog, TestSettings.modules())

    private val dbUser = User(username = "Neu", discordIdLong = MEMBER_ID, id = 1)
    private val member = mock(Member::class.java)
    private val event = mock(GuildMemberJoinEvent::class.java)

    @Suppress("UNCHECKED_CAST")
    private val ban = mock(AuditableRestAction::class.java) as AuditableRestAction<Void>

    @BeforeEach
    fun youngAccountJoins() {
        val discordUser = mock(net.dv8tion.jda.api.entities.User::class.java)
        `when`(discordUser.idLong).thenReturn(MEMBER_ID)
        `when`(discordUser.effectiveName).thenReturn("Neu")
        `when`(discordUser.name).thenReturn("neu")
        `when`(event.user).thenReturn(discordUser)
        `when`(event.member).thenReturn(member)
        `when`(member.ban(7, TimeUnit.DAYS)).thenReturn(ban)
        `when`(gateway.sendsToDiscord()).thenReturn(true)
        `when`(userService.updateUserMemberShip(DiscordId(MEMBER_ID), "Neu", "neu", DiscordEventType.JOINED)).thenReturn(dbUser)
        `when`(securityCheckService.checkAccountAge(dbUser, DiscordId(MEMBER_ID), 0))
            .thenReturn(SecurityCheckResult(passed = false, reason = SecurityCheckReason.ACCOUNT_TOO_YOUNG, accountAgeDays = 1, minAgeDays = 14))
    }

    @Test
    fun `switch on bans the young account from Discord and skips the greeting`() {
        `when`(securityCheckService.discordBanForYoungAccounts()).thenReturn(true)
        listener.onGuildMemberJoin(event)
        verify(ban).queue()
        verify(welcome).onMemberJoined(member, true)
        verify(discordLog).memberJoined(member, 0, true)
    }

    @Test
    fun `switch off keeps the young account on Discord and greets it`() {
        `when`(securityCheckService.discordBanForYoungAccounts()).thenReturn(false)
        listener.onGuildMemberJoin(event)
        verify(member, never()).ban(7, TimeUnit.DAYS)
        verify(welcome).onMemberJoined(member, false)
    }

    private companion object {
        const val MEMBER_ID = 7L
    }
}
