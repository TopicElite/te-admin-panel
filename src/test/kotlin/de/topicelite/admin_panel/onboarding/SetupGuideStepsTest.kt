package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordGatewayStatus
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.driver.controllers.SettingsTabs
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleOverview
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.onboarding.steps.DiscordBotStep
import de.topicelite.admin_panel.onboarding.steps.DiscordChannelsStep
import de.topicelite.admin_panel.onboarding.steps.DiscordRolesStep
import de.topicelite.admin_panel.onboarding.steps.GameServerStep
import de.topicelite.admin_panel.onboarding.steps.IntegrationRow
import de.topicelite.admin_panel.onboarding.steps.IntegrationsStep
import de.topicelite.admin_panel.onboarding.steps.AppearanceStep
import de.topicelite.admin_panel.onboarding.steps.LoginProvidersStep
import de.topicelite.admin_panel.onboarding.steps.ModulesStep
import de.topicelite.admin_panel.onboarding.steps.TeamStep
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.fivem.WhitelistGate
import de.topicelite.admin_panel.services.fivem.WhitelistState
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TimeZoneSettings
import de.topicelite.admin_panel.sso.LoginProviderOverview
import net.dv8tion.jda.api.Permission
import org.mockito.Mockito.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.env.MockEnvironment
import org.springframework.ui.ExtendedModelMap
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The core steps read their state from the real settings; here with mocked services. */
class SetupGuideStepsTest {

    private val settings: SettingsService = mock(SettingsService::class.java)
    private val forms: GuideSettingsForms = mock(GuideSettingsForms::class.java)
    private val moduleService: ModuleService = mock(ModuleService::class.java)

    @Test
    fun `the bot step follows the gateway`() {
        val gateway = mock(DiscordGateway::class.java)
        val step = DiscordBotStep(gateway, settings, forms)

        `when`(gateway.status).thenReturn(DiscordGatewayStatus.NOT_CONFIGURED)
        assertEquals(StepState.OPEN, step.status().state)

        `when`(gateway.status).thenReturn(DiscordGatewayStatus.FAILED)
        `when`(gateway.failure).thenReturn("Der Bot ist nicht Mitglied des Servers 1")
        assertEquals(StepStatus.problem(UiMessage("guide.step.discord-bot.status.failed", "Der Bot ist nicht Mitglied des Servers 1")), step.status())

        `when`(gateway.status).thenReturn(DiscordGatewayStatus.READY)
        assertEquals(StepState.DONE, step.status().state)
    }

    @Test
    fun `the invite link names the application, the server and the needed permissions`() {
        val gateway = mock(DiscordGateway::class.java)
        `when`(gateway.status).thenReturn(DiscordGatewayStatus.NOT_CONFIGURED)
        `when`(settings.find(LoginSettings.DISCORD_CLIENT_ID)).thenReturn("123456789012345678")
        `when`(settings.find(DiscordSettings.GUILD_ID)).thenReturn("876543210987654321")
        val model = ExtendedModelMap()

        DiscordBotStep(gateway, settings, forms).addTo(model)

        val url = model["botInviteUrl"] as String
        assertContains(url, "client_id=123456789012345678")
        assertContains(url, "scope=bot%20applications.commands")
        assertContains(url, "guild_id=876543210987654321")
        assertContains(url, "permissions=${Permission.getRaw(DiscordBotStep.PERMISSIONS)}")
        assertFalse(Permission.ADMINISTRATOR in DiscordBotStep.PERMISSIONS, "never ask for administrator")
    }

    @Test
    fun `without the login's client ID there is no invite link`() {
        val gateway = mock(DiscordGateway::class.java)
        `when`(gateway.status).thenReturn(DiscordGatewayStatus.NOT_CONFIGURED)
        val model = ExtendedModelMap()

        DiscordBotStep(gateway, settings, forms).addTo(model)

        assertNull(model["botInviteUrl"])
    }

    @Test
    fun `roles are done with a team role and a problem while the whitelist cannot be checked`() {
        val bindings = mock(DiscordBindingService::class.java)
        val whitelist = mock(WhitelistGate::class.java)
        val step = DiscordRolesStep(bindings, mock(de.topicelite.admin_panel.discord.gateway.DiscordBindingForm::class.java), whitelist)

        `when`(whitelist.state()).thenReturn(WhitelistState.OFF)
        `when`(bindings.boundRoles()).thenReturn(emptyMap())
        assertEquals(StepState.OPEN, step.status().state)

        `when`(bindings.boundRoles()).thenReturn(mapOf(RoleBindingPurpose.TEAM to setOf(1L, 2L)))
        assertEquals(StepState.DONE, step.status().state)

        `when`(whitelist.state()).thenReturn(WhitelistState.ROLE_NOT_BOUND)
        assertEquals(StepState.PROBLEM, step.status().state)
        assertEquals(setOf(DiscordBotStep.KEY), step.requires)
    }

    @Test
    fun `servers are a problem while an SSH host key is not confirmed`() {
        val servers = mock(GameServerService::class.java)
        val step = GameServerStep(servers, mock(GameServerRoles::class.java))

        `when`(servers.all()).thenReturn(emptyList())
        assertEquals(StepState.OPEN, step.status().state)

        val live = GameServer(key = "live", name = "Live", fileAccess = FileAccessType.SSH, sshHost = "192.0.2.5", id = 1)
        `when`(servers.all()).thenReturn(listOf(live))
        assertEquals(StepState.PROBLEM, step.status().state)
        assertContains(TestMessages.german(step.status().detail!!), "Live")

        live.sshHostKeys = "ssh-ed25519 AAAA"
        assertEquals(StepState.DONE, step.status().state)
    }

    @Test
    fun `several servers of a kind without a chosen one leave the step open`() {
        val servers = mock(GameServerService::class.java)
        val roles = mock(GameServerRoles::class.java)
        val step = GameServerStep(servers, roles)
        val a = GameServer(key = "a", name = "Test A", kind = GameServerKind.TEST, id = 1)
        val b = GameServer(key = "b", name = "Test B", kind = GameServerKind.TEST, id = 2)
        `when`(servers.all()).thenReturn(listOf(a, b))

        assertEquals(StepState.OPEN, step.status().state)
        assertContains(TestMessages.german(step.status().detail!!), TestMessages.german(UiMessage(ServerRole.WORKSHOP.labelKey)))

        `when`(roles.server(ServerRole.WORKSHOP)).thenReturn(b)
        assertEquals(StepState.DONE, step.status().state)
        assertContains(TestMessages.german(step.status().detail!!), "Test B")

        a.primaryServer = true
        assertEquals(StepState.OPEN, step.status().state, "game data comes from the main server's database")
        assertContains(TestMessages.german(step.status().detail!!), "Spiel-Datenbank")
        a.databaseHost = "game-db"
        assertEquals(StepState.DONE, step.status().state)
    }

    @Test
    fun `modules count as chosen once anyone switched one`() {
        val step = ModulesStep(moduleService, mock(ModuleOverview::class.java))
        `when`(moduleService.enabledModules()).thenReturn(emptyList())

        `when`(moduleService.anySwitched()).thenReturn(false)
        assertEquals(StepState.OPEN, step.status().state)

        `when`(moduleService.anySwitched()).thenReturn(true)
        assertEquals(StepState.DONE, step.status().state)
    }

    @Test
    fun `integrations appear only while one is switched on, done once each has access data`() {
        val tabs = SettingsTabs(moduleService)
        val step = IntegrationsStep(moduleService, settings, tabs)

        `when`(moduleService.isEnabled(anyString())).thenReturn(false)
        assertFalse(step.applies(), "all integrations are off by default")

        `when`(moduleService.isEnabled(anyString())).thenReturn(true)
        assertTrue(step.applies())
        assertEquals(StepState.OPEN, step.status().state)
        val open = TestMessages.german(step.status().detail!!)
        assertContains(open, "Grafana")
        assertFalse(open.contains(TestMessages.german(UiMessage(SettingCategory.ROADMAP.labelKey))), "feature settings are no access data")

        val model = ExtendedModelMap()
        step.addTo(model)
        val rows = model["integrations"] as List<*>
        assertContains(rows.map { (it as IntegrationRow).path }, "/settings/integrations/grafana")

        de.topicelite.admin_panel.settings.SettingsRegistry.all.forEach { `when`(settings.isSet(it)).thenReturn(true) }
        assertEquals(StepState.DONE, step.status().state)
    }

    @Test
    fun `team is done with an admin, owner-only, and lists no owner as admin`() {
        val env = MockEnvironment().withProperty(PanelOwners.PROPERTY, "111111111111111111")
        val owners = PanelOwners(env)
        PanelOwners.install(owners)
        try {
            val webUsers = mock(WebUserRepository::class.java)
            val bindings = mock(DiscordBindingService::class.java)
            `when`(bindings.boundRoles()).thenReturn(emptyMap())
            val step = TeamStep(webUsers, bindings, owners)

            `when`(webUsers.findAllByAdministratorGrantedTrue()).thenReturn(emptyList())
            assertEquals(StepState.OPEN, step.status().state)

            // NAM-003: the team role is bound and the owner holds it; the owner alone is no team
            `when`(bindings.boundRoles()).thenReturn(mapOf(RoleBindingPurpose.TEAM to setOf(333333333333333333L)))
            `when`(webUsers.countByWebUserActiveTrueAndBlockedFalse()).thenReturn(1L)
            `when`(webUsers.countByWebUserActiveTrueAndBlockedFalseAndUserDiscordIdLongNotIn(setOf(111111111111111111L))).thenReturn(0L)
            assertEquals(StepState.OPEN, step.status().state, "the owner is not counted as a team member")
            `when`(webUsers.countByWebUserActiveTrueAndBlockedFalseAndUserDiscordIdLongNotIn(setOf(111111111111111111L))).thenReturn(1L)
            assertEquals(StepState.DONE, step.status().state)
            `when`(bindings.boundRoles()).thenReturn(emptyMap())

            val former = WebUser(user = User(username = "Owner", discordIdLong = 111111111111111111L), administratorGranted = true)
            val admin = WebUser(user = User(username = "Admin", discordIdLong = 222222222222222222L), administratorGranted = true)
            `when`(webUsers.findAllByAdministratorGrantedTrue()).thenReturn(listOf(former, admin))
            assertEquals(StepState.DONE, step.status().state)
            assertEquals(true, step.ownerOnly)

            val model = ExtendedModelMap()
            step.addTo(model)
            assertEquals(listOf(admin), model["admins"])
        } finally {
            PanelOwners.install(null)
        }
    }

    @Test
    fun `appearance stays open until the time zone is chosen`() {
        val step = AppearanceStep(settings, forms)
        assertEquals(StepState.OPEN, step.status().state)

        val zoneHint = UiMessage("guide.step.appearance.status.zone-default")
        `when`(settings.isSet(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn(true)
        val languageOnly = step.status()
        assertEquals(StepState.OPEN, languageOnly.state, "the default UTC does not count as chosen")
        assertEquals(StepStatus.SENTENCES, languageOnly.detail?.key)
        assertEquals(zoneHint, languageOnly.detail?.args?.last(), "the unchosen time zone is named")

        // a stored zone, UTC included (explicitChoice), finishes the step
        `when`(settings.isSet(TimeZoneSettings.TIME_ZONE)).thenReturn(true)
        val withZone = step.status()
        assertEquals(StepState.DONE, withZone.state)
        assertEquals("guide.step.appearance.status.set", withZone.detail?.key)
        assertTrue(TimeZoneSettings.TIME_ZONE.explicitChoice)
    }

    @Test
    fun `every core step has its texts in every language`() {
        val bindings = mock(DiscordBindingService::class.java)
        val bindingForm = mock(de.topicelite.admin_panel.discord.gateway.DiscordBindingForm::class.java)
        val owners = PanelOwners(MockEnvironment())
        val steps: List<SetupGuideStep> = listOf(
            AppearanceStep(settings, forms),
            ModulesStep(moduleService, mock(ModuleOverview::class.java)),
            DiscordBotStep(mock(DiscordGateway::class.java), settings, forms),
            DiscordRolesStep(bindings, bindingForm, mock(WhitelistGate::class.java)),
            DiscordChannelsStep(bindings, bindingForm, moduleService),
            GameServerStep(mock(GameServerService::class.java), mock(GameServerRoles::class.java)),
            IntegrationsStep(moduleService, settings, SettingsTabs(moduleService)),
            TeamStep(mock(WebUserRepository::class.java), bindings, owners),
            LoginProvidersStep(mock(LoginProviderOverview::class.java)),
        )
        val source = PanelMessageSource()
        val missing = PanelLanguage.entries.flatMap { language ->
            steps.flatMap { listOf(it.titleKey, it.purposeKey, it.withoutItKey) }
                .filter { source.getMessage(it, null, null, language.locale) == null }
                .map { "${language.tag}: $it" }
        }
        assertEquals(emptyList(), missing)
        val enumKeys = GameServerKind.entries.map { it.pluralKey } + ServerRole.entries.map { it.descriptionKey } +
            de.topicelite.admin_panel.gameserver.GameServerSecret.entries.map { it.labelKey }
        assertEquals(emptyList(), enumKeys.filter { source.getMessage(it, null, null, PanelLanguage.GERMAN.locale) == null })
    }
}
