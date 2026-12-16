package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.StoredMessageTemplateRepository
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordGatewayStatus
import de.topicelite.admin_panel.discord.gateway.DiscordUnavailableException
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.models.PlayerConnectRequest
import de.topicelite.admin_panel.repositories.ConfigQueueRankingRepository
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.security.SecurityCheckResult
import de.topicelite.admin_panel.services.security.SecurityCheckService
import de.topicelite.admin_panel.services.settings.MaintenanceService
import de.topicelite.admin_panel.settings.Applies
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsRegistry
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TestSettings
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.requests.restaction.CacheRestAction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.OffsetDateTime
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The switch "Whitelist erforderlich" in the whole join check, with a real [WhitelistGate]. */
class PlayerConnectWhitelistTest {

    private val user = User(username = "Spieler", discordIdLong = PLAYER_ID, id = 1)
    private val settings = mock(SettingsService::class.java)
    private val bindings = mock(DiscordBindingService::class.java)
    private val gateway = mock(DiscordGateway::class.java)
    private val guild = mock(Guild::class.java)
    private val userService = mock(UserService::class.java)
    private val securityCheckService = mock(SecurityCheckService::class.java)
    private val gate = WhitelistGate(settings, bindings, gateway)
    private val service = PlayerConnectService(
        userService,
        mock(FiveMUserService::class.java),
        mock(UserBanService::class.java),
        mock(UserTempBanService::class.java),
        securityCheckService,
        gateway,
        gate,
        mock(ConfigQueueRankingRepository::class.java),
        mock(MaintenanceService::class.java),
        DiscordTemplateService(
            mock(StoredMessageTemplateRepository::class.java), mock(PanelAuditEntryRepository::class.java),
            mock(Branding::class.java), settings, MainConfig(), gateway,
        ),
        TestSettings.modules(),
        settings,
    )

    @BeforeEach
    fun connectedBot() {
        `when`(settings.get(DiscordSettings.MEMBERSHIP_REQUIRED)).thenReturn(true)
        // The card texts are asserted in German: system language German
        `when`(settings.find(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("de")
        `when`(userService.getUserByDiscordIdLong(DiscordId(PLAYER_ID))).thenReturn(user)
        `when`(securityCheckService.checkPlayer(user, DiscordId(PLAYER_ID), 0)).thenReturn(SecurityCheckResult(passed = true))
        `when`(gateway.guild()).thenReturn(guild)
        `when`(gateway.requireGuild()).thenReturn(guild)
        val member = member()
        @Suppress("UNCHECKED_CAST")
        val action = mock(CacheRestAction::class.java) as CacheRestAction<Member>
        `when`(action.complete()).thenReturn(member)
        `when`(guild.retrieveMemberById(PLAYER_ID)).thenReturn(action)
    }

    private fun member(): Member {
        val discordUser = mock(net.dv8tion.jda.api.entities.User::class.java)
        `when`(discordUser.name).thenReturn("spieler")
        val member = mock(Member::class.java)
        `when`(member.idLong).thenReturn(PLAYER_ID)
        `when`(member.effectiveName).thenReturn("Spieler")
        `when`(member.user).thenReturn(discordUser)
        `when`(member.effectiveAvatarUrl).thenReturn("https://example.com/a.png")
        `when`(member.timeJoined).thenReturn(OffsetDateTime.now())
        return member
    }

    private fun required(value: Boolean) {
        `when`(settings.get(DiscordSettings.WHITELIST_REQUIRED)).thenReturn(value)
    }

    private fun roleBound(existsInDiscord: Boolean = true) {
        `when`(bindings.boundRoles()).thenReturn(mapOf(RoleBindingPurpose.WHITELISTED to setOf(ROLE_ID)))
        if (existsInDiscord) {
            val role = mock(Role::class.java)
            `when`(guild.getRoleById(ROLE_ID)).thenReturn(role)
        }
    }

    private fun botOffline() {
        `when`(gateway.guild()).thenReturn(null)
        `when`(gateway.requireGuild()).thenThrow(DiscordUnavailableException(DiscordGatewayStatus.FAILED))
    }

    private fun join() = service.checkPlayerConnect(
        PlayerConnectRequest("Spieler", "discord:$PLAYER_ID", null, null, null, null, null, null),
    )

    private fun assertRejectedAsUnavailable(state: WhitelistState) {
        assertEquals(state, gate.state())
        val response = join()
        assertFalse(response.allowed)
        assertFalse(response.notWhitelisted)
        assertFalse(response.notOnDiscord)
        assertContains(response.message, "Die Whitelist lässt sich im Moment nicht prüfen")
    }

    @Test
    fun `switch is a live setting and off by default`() {
        assertEquals(false, DiscordSettings.WHITELIST_REQUIRED.default)
        assertEquals(Applies.LIVE, DiscordSettings.WHITELIST_REQUIRED.applies)
        assertEquals(DiscordSettings.WHITELIST_REQUIRED, SettingsRegistry.find("discord.whitelist-required"))
    }

    @Test
    fun `off lets players in without a role`() {
        required(false)
        assertTrue(join().allowed)
    }

    @Test
    fun `off ignores a bound role`() {
        required(false)
        roleBound()
        assertNull(gate.state().problem)
        assertTrue(join().allowed)
    }

    @Test
    fun `on with a role lets whitelisted players in`() {
        required(true)
        roleBound()
        `when`(userService.isUserWhitelisted(user)).thenReturn(true)
        assertTrue(join().allowed)
    }

    @Test
    fun `on with a role rejects players without it`() {
        required(true)
        roleBound()
        val response = join()
        assertFalse(response.allowed)
        assertTrue(response.notWhitelisted)
    }

    @Test
    fun `on without a bound role rejects everyone`() {
        required(true)
        `when`(userService.isUserWhitelisted(user)).thenReturn(true)
        assertRejectedAsUnavailable(WhitelistState.ROLE_NOT_BOUND)
    }

    @Test
    fun `on with a role deleted in Discord rejects everyone`() {
        required(true)
        roleBound(existsInDiscord = false)
        `when`(userService.isUserWhitelisted(user)).thenReturn(true)
        assertRejectedAsUnavailable(WhitelistState.ROLE_MISSING)
    }

    @Test
    fun `on without a connected bot rejects everyone`() {
        required(true)
        roleBound()
        botOffline()
        `when`(userService.isUserWhitelisted(user)).thenReturn(true)
        assertRejectedAsUnavailable(WhitelistState.BOT_NOT_READY)
    }

    @Test
    fun `off without a connected bot still fails the membership check`() {
        required(false)
        botOffline()
        val response = join()
        assertFalse(response.allowed)
        assertTrue(response.notOnDiscord)
    }

    @Test
    fun `switching takes effect with the next join`() {
        roleBound()
        required(false)
        assertTrue(join().allowed)
        required(true)
        assertFalse(join().allowed)
    }

    private companion object {
        const val PLAYER_ID = 7L
        const val ROLE_ID = 70L
    }
}
