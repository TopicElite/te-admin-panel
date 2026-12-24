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
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.models.PlayerConnectRequest
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.repositories.ConfigQueueRankingRepository
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.security.SecurityCheckReason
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
import net.dv8tion.jda.api.requests.restaction.CacheRestAction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner switches of the join check: Discord membership (`discord.membership-required`) and the minimum account
 * age reported to te_staff for its fallback check (`accountAgeMinDays`).
 */
class PlayerConnectRulesTest {

    private val user = User(username = "Spieler", discordIdLong = PLAYER_ID, id = 1)
    private val settings = mock(SettingsService::class.java)
    private val gateway = mock(DiscordGateway::class.java)
    private val guild = mock(Guild::class.java)
    private val userService = mock(UserService::class.java)
    private val securityCheckService = mock(SecurityCheckService::class.java)
    private val banService = mock(UserBanService::class.java)
    private val fiveMUserService = mock(FiveMUserService::class.java)
    private val maintenance = mock(MaintenanceService::class.java)
    private val gate = WhitelistGate(settings, mock(DiscordBindingService::class.java), gateway)

    private fun service(modules: ModuleService = TestSettings.modules()) = PlayerConnectService(
        userService,
        fiveMUserService,
        banService,
        mock(UserTempBanService::class.java),
        securityCheckService,
        gateway,
        gate,
        mock(ConfigQueueRankingRepository::class.java),
        maintenance,
        DiscordTemplateService(
            mock(StoredMessageTemplateRepository::class.java), mock(PanelAuditEntryRepository::class.java),
            mock(Branding::class.java), settings, MainConfig(), gateway,
        ),
        modules,
        settings,
    )

    @BeforeEach
    fun playerNotOnTheDiscordServer() {
        `when`(settings.find(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("de")
        `when`(settings.get(DiscordSettings.WHITELIST_REQUIRED)).thenReturn(false)
        `when`(userService.getUserByDiscordIdLong(DiscordId(PLAYER_ID))).thenReturn(user)
        `when`(securityCheckService.checkPlayer(user, DiscordId(PLAYER_ID), 0)).thenReturn(SecurityCheckResult(passed = true))
        `when`(gateway.guild()).thenReturn(guild)
        `when`(gateway.requireGuild()).thenReturn(guild)
        @Suppress("UNCHECKED_CAST")
        val action = mock(CacheRestAction::class.java) as CacheRestAction<Member>
        `when`(action.complete()).thenReturn(null)
        `when`(guild.retrieveMemberById(PLAYER_ID)).thenReturn(action)
    }

    private fun membershipRequired(value: Boolean) {
        `when`(settings.get(DiscordSettings.MEMBERSHIP_REQUIRED)).thenReturn(value)
    }

    private fun botOffline() {
        `when`(gateway.guild()).thenReturn(null)
        `when`(gateway.requireGuild()).thenThrow(DiscordUnavailableException(DiscordGatewayStatus.FAILED))
    }

    private fun join(service: PlayerConnectService = service(), server: GameServer? = null) = service.checkPlayerConnect(
        PlayerConnectRequest("Spieler", "discord:$PLAYER_ID", null, null, null, null, null, null),
        server,
    )

    private fun testServer(enforceBans: Boolean) = GameServer().apply { key = "test"; id = 2; this.enforceBans = enforceBans }

    @Test
    fun `bans apply on every server unless the server switches them off`() {
        membershipRequired(false)
        `when`(banService.getActiveBan(user)).thenReturn(UserBan(affectedUser = user, reason = "Cheating"))
        assertTrue(join().banned, "main server")
        assertTrue(join(server = testServer(enforceBans = true)).banned, "test server with the switch on")
        assertTrue(join(server = testServer(enforceBans = false)).allowed, "test server with the switch off")
        assertTrue(join(server = GameServer().apply { key = "live"; primaryServer = true; enforceBans = false }).banned,
            "the main server always checks")
    }

    @Test
    fun `another server keeps no identifiers and has no maintenance mode`() {
        membershipRequired(false)
        `when`(maintenance.isActive()).thenReturn(true)
        val answer = join(server = testServer(enforceBans = true))
        assertTrue(answer.allowed)
        assertFalse(answer.maintenanceActive)
        assertTrue(mockingDetails(fiveMUserService).invocations.none { it.method.name == "createOrUpdateFiveMUserWithIds" })
        assertTrue(join().maintenanceActive, "the main server keeps its maintenance mode")
    }

    @Test
    fun `membership is a live setting and required by default`() {
        assertEquals(true, DiscordSettings.MEMBERSHIP_REQUIRED.default)
        assertEquals(Applies.LIVE, DiscordSettings.MEMBERSHIP_REQUIRED.applies)
        assertEquals(DiscordSettings.MEMBERSHIP_REQUIRED, SettingsRegistry.find("discord.membership-required"))
    }

    @Test
    fun `required membership refuses players who are not on the Discord server`() {
        membershipRequired(true)
        val response = join()
        assertFalse(response.allowed)
        assertTrue(response.notOnDiscord)
    }

    @Test
    fun `without required membership players outside the Discord server get in`() {
        membershipRequired(false)
        assertTrue(join().allowed)
    }

    @Test
    fun `without required membership a missing bot no longer locks everyone out`() {
        membershipRequired(false)
        botOffline()
        assertTrue(join().allowed)
    }

    @Test
    fun `a required whitelist still needs the bot when membership is off`() {
        membershipRequired(false)
        botOffline()
        `when`(settings.get(DiscordSettings.WHITELIST_REQUIRED)).thenReturn(true)
        val response = join()
        assertFalse(response.allowed)
        assertFalse(response.notOnDiscord)
    }

    @Test
    fun `without required membership the security check still runs`() {
        membershipRequired(false)
        `when`(securityCheckService.checkPlayer(user, DiscordId(PLAYER_ID), 0))
            .thenReturn(SecurityCheckResult(passed = false, reason = SecurityCheckReason.ACCOUNT_TOO_YOUNG, accountAgeDays = 2, minAgeDays = 14))
        val response = join()
        assertFalse(response.allowed)
        assertTrue(response.securityBan)
    }

    @Test
    fun `every answer carries the minimum account age for the fallback of te_staff`() {
        `when`(securityCheckService.connectAccountAgeMinDays()).thenReturn(14)
        membershipRequired(false)
        assertEquals(14, join().accountAgeMinDays)
        membershipRequired(true)
        val refused = join()
        assertFalse(refused.allowed)
        assertEquals(14, refused.accountAgeMinDays)
    }

    @Test
    fun `account age is reported as off while the security module is off`() {
        `when`(securityCheckService.connectAccountAgeMinDays()).thenReturn(14)
        membershipRequired(false)
        assertEquals(0, join(service(TestSettings.modules(PanelModules.USERS.key))).accountAgeMinDays)
    }

    private companion object {
        const val PLAYER_ID = 7L
    }
}
