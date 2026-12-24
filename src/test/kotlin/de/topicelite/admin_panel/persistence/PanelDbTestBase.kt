package de.topicelite.admin_panel.persistence

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.entities.UserWarn
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.setup.SetupCode
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordChannelBindingRepository
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordRoleBindingRepository
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.setup.SetupCodeRepository
import org.mockito.Mockito.mock
import de.topicelite.admin_panel.setup.SetupPurpose
import de.topicelite.admin_panel.setup.SetupService
import de.topicelite.admin_panel.repositories.AcePermissionTemplateRepository
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.QuickLinkRepository
import de.topicelite.admin_panel.repositories.SanctionRepository
import de.topicelite.admin_panel.entities.TxAdminActionLog
import de.topicelite.admin_panel.entities.TxAdminConfigFile
import de.topicelite.admin_panel.entities.TxAdminConfigRevision
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerForm
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoleCleanup
import de.topicelite.admin_panel.gameserver.GameServerRoleRepository
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.serverKey
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.gameserver.GameServerRepository
import de.topicelite.admin_panel.gameserver.GameServerSaveResult
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.GameServerValidator
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.repositories.TxAdminActionLogRepository
import de.topicelite.admin_panel.repositories.TxAdminConfigFileRepository
import de.topicelite.admin_panel.repositories.TxAdminConfigRevisionRepository
import de.topicelite.admin_panel.services.txadmin.TxAdminServerCleanup
import de.topicelite.admin_panel.modules.ModuleGuardInterceptor
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleStateRepository
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.modules.PanelPermissions
import de.topicelite.admin_panel.settings.AuditKind
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.PanelSettingRepository
import de.topicelite.admin_panel.settings.Applies
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.SecretCipher
import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.mock.env.MockEnvironment
import java.util.Base64
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.session.Session
import org.springframework.session.SessionRepository
import org.springframework.session.jdbc.JdbcIndexedSessionRepository
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.JdbcDatabaseContainer
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.LocalDateTime
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Panel database against a real database: Liquibase creates the schema, Hibernate validates it
 * (`ddl-auto=validate`), plus the queries with hand-written SQL. One subclass per supported database
 * (MariaDB, MySQL, PostgreSQL); without Docker the tests are skipped.
 */
@DataJpaTest(
    properties = [
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.yaml",
        "logging.file.name=build/test-logs/panel-db-test.log",
    ]
)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
abstract class PanelDbTestBase {

    @Autowired lateinit var dataSource: DataSource
    @Autowired lateinit var entityManager: EntityManager
    @Autowired lateinit var transactionManager: PlatformTransactionManager
    @Autowired lateinit var fiveMUserRepository: FiveMUserRepository
    @Autowired lateinit var quickLinkRepository: QuickLinkRepository
    @Autowired lateinit var aceTemplateRepository: AcePermissionTemplateRepository
    @Autowired lateinit var panelSettingRepository: PanelSettingRepository
    @Autowired lateinit var auditRepository: PanelAuditEntryRepository
    @Autowired lateinit var moduleStateRepository: ModuleStateRepository
    @Autowired lateinit var setupCodeRepository: SetupCodeRepository
    @Autowired lateinit var roleBindingRepository: DiscordRoleBindingRepository
    @Autowired lateinit var channelBindingRepository: DiscordChannelBindingRepository
    @Autowired lateinit var gameServerRepository: GameServerRepository
    @Autowired lateinit var configFileRepository: TxAdminConfigFileRepository
    @Autowired lateinit var configRevisionRepository: TxAdminConfigRevisionRepository
    @Autowired lateinit var actionLogRepository: TxAdminActionLogRepository
    @Autowired lateinit var serverRoleRepository: GameServerRoleRepository
    @Autowired lateinit var deployRequestRepository: DeployRequestRepository
    @Autowired lateinit var planeForumTagRepository: de.topicelite.admin_panel.repositories.PlaneForumTagRepository
    @Autowired lateinit var planeProjectRepository: de.topicelite.admin_panel.repositories.PlaneProjectRepository
    @Autowired lateinit var planeStateRepository: de.topicelite.admin_panel.repositories.PlaneStateRepository
    @Autowired lateinit var planeDeployStageRepository: de.topicelite.admin_panel.repositories.PlaneDeployStageRepository
    @Autowired lateinit var loginProviderRepository: de.topicelite.admin_panel.sso.LoginProviderRepository
    @Autowired lateinit var loginProviderGroupRepository: de.topicelite.admin_panel.sso.LoginProviderGroupRepository
    @Autowired lateinit var loginIdentityRepository: de.topicelite.admin_panel.sso.UserLoginIdentityRepository
    @Autowired lateinit var toolGroupRepository: de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
    @Autowired lateinit var storedTemplateRepository: de.topicelite.admin_panel.discord.templates.StoredMessageTemplateRepository
    @Autowired lateinit var ingameReportRepository: de.topicelite.admin_panel.repositories.IngameReportRepository
    @Autowired lateinit var ingameReportPlayerRepository: de.topicelite.admin_panel.repositories.IngameReportPlayerRepository
    @Autowired lateinit var teamActionRepository: de.topicelite.admin_panel.teamlog.TeamActionRepository
    @Autowired lateinit var changelogRepository: de.topicelite.admin_panel.repositories.ChangelogRepository
    @Autowired lateinit var releaseImportRepository: de.topicelite.admin_panel.repositories.ChangelogReleaseImportRepository
    @Autowired lateinit var resourceUpdateRepository: de.topicelite.admin_panel.entities.ResourceUpdateRunRepository

    @Test
    fun `Liquibase schema passes Hibernate validation`() {
        // The context starts only if Liquibase runs through and validate finds nothing.
        assertEquals(0, fiveMUserRepository.count())
    }

    @Test
    fun `release notes are remembered by version and the list breaks ties by id`() {
        releaseImportRepository.saveAll(listOf("1.0.0", "1.0.1").map { de.topicelite.admin_panel.entities.ChangelogReleaseImport(releaseVersion = it) })
        val at = java.time.LocalDateTime.of(2026, 12, 16, 12, 0)
        val older = changelogRepository.save(de.topicelite.admin_panel.entities.Changelog(title = "A", version = "1.0.0", createdAt = at))
        val newer = changelogRepository.save(de.topicelite.admin_panel.entities.Changelog(title = "B", version = "1.0.1", createdAt = at))
        entityManager.flush()
        entityManager.clear()

        assertEquals(setOf("1.0.0", "1.0.1"), releaseImportRepository.findAll().map { it.releaseVersion }.toSet())
        assertEquals(listOf(newer.id, older.id), changelogRepository.findAllByOrderByCreatedAtDescIdDesc().map { it.id })
    }

    @Test
    fun `changelog translations are stored per language and go with their entry`() {
        val saved = changelogRepository.save(
            de.topicelite.admin_panel.entities.Changelog(
                title = "Title", version = "1.1.0", body = "- point",
                translations = mutableMapOf("de" to de.topicelite.admin_panel.entities.ChangelogText("Titel", "- Punkt")),
            ),
        )
        entityManager.flush()
        entityManager.clear()

        fun rows() = (entityManager.createNativeQuery("SELECT COUNT(*) FROM changelog_translation WHERE changelog_id = :id")
            .setParameter("id", saved.id).singleResult as Number).toLong()
        val loaded = changelogRepository.findById(saved.id!!).get()
        assertEquals(mapOf("de" to de.topicelite.admin_panel.entities.ChangelogText("Titel", "- Punkt")), loaded.translations)
        assertEquals(1L, rows())
        changelogRepository.delete(loaded)
        entityManager.flush()
        assertEquals(0L, rows())
    }

    @Test
    fun `columns the entities always fill are NOT NULL`() {
        val nullable = dataSource.connection.use { connection ->
            listOf("users" to "username", "users" to "discord_id_long", "user_warn" to "reason").associate { (table, column) ->
                "$table.$column" to connection.metaData.getColumns(connection.catalog, connection.schema, table, column).use { rows ->
                    assertTrue(rows.next(), "$table.$column exists")
                    rows.getString("IS_NULLABLE")
                }
            }
        }
        assertEquals(mapOf("users.username" to "NO", "users.discord_id_long" to "NO", "user_warn.reason" to "NO"), nullable)
    }

    @Test
    fun `reports involving a player list each report once, newest first, without his own`() {
        val reports = ingameReportRepository
        val players = ingameReportPlayerRepository
        fun report(reporter: Long, minutesAgo: Long) = reports.save(
            de.topicelite.admin_panel.entities.IngameReport(
                reporterDiscordId = reporter, topic = "T$minutesAgo",
                createdAt = java.time.LocalDateTime.now().minusMinutes(minutesAgo),
            ),
        )
        fun player(report: de.topicelite.admin_panel.entities.IngameReport, discordId: Long, serverId: Int, reporter: Boolean = false) =
            players.save(de.topicelite.admin_panel.entities.IngameReportPlayer(report = report, serverId = serverId, discordId = discordId, reporter = reporter))

        val older = report(reporter = 1, minutesAgo = 30)
        val newer = report(reporter = 2, minutesAgo = 5)
        val own = report(reporter = 7, minutesAgo = 1)
        player(older, discordId = 7, serverId = 10)
        player(older, discordId = 7, serverId = 11) // captured twice in the same report: still one row
        player(newer, discordId = 7, serverId = 12)
        player(own, discordId = 7, serverId = 13, reporter = true)
        entityManager.flush()
        entityManager.clear()

        val involved = reports.findInvolving(7, org.springframework.data.domain.PageRequest.of(0, 50))
        assertEquals(listOf(newer.id, older.id), involved.map { it.id })
        assertEquals(2, reports.countInvolving(7))
    }

    @Test
    fun `Plane mappings are replaced as a whole and audited`() {
        val service = de.topicelite.admin_panel.services.plane.PlaneMappingService(
            planeForumTagRepository, planeProjectRepository, planeStateRepository, planeDeployStageRepository, auditRepository, entityManager,
        )
        fun mappings(project: String, state: String) = de.topicelite.admin_panel.services.plane.PlaneMappings(
            forumTags = listOf(de.topicelite.admin_panel.entities.PlaneForumTag("Script", project)),
            projects = listOf(de.topicelite.admin_panel.entities.PlaneProject(project, "Projekt $project", tasks = true, deploys = false)),
            states = listOf(
                de.topicelite.admin_panel.entities.PlaneState(state, "Fixed", archive = true, roadmapSection = de.topicelite.admin_panel.enums.RoadmapSection.TESTING),
                de.topicelite.admin_panel.entities.PlaneState("Unmapped"),
            ),
            deployStages = mapOf(de.topicelite.admin_panel.entities.PlaneDeployStage.LIVE to state),
        )

        service.replace(mappings("SCRIPT", "Auf Dem Live"), "A")
        service.replace(mappings("SCRIPT", "Auf Dem Live"), "A") // unchanged: no second audit line
        service.replace(mappings("MAPS", "Live"), "B")
        entityManager.flush()
        entityManager.clear()

        assertEquals(listOf("MAPS"), planeProjectRepository.findAll().map { it.identifier })
        assertEquals("MAPS", planeForumTagRepository.findById("Script").orElseThrow().projectIdentifier)
        assertEquals(listOf("Live"), planeStateRepository.findAll().map { it.stateName }, "unmapped states are not stored")
        assertEquals("Live", planeDeployStageRepository.findAll().single().stateName)
        assertEquals(2, auditRepository.findAllBySubjectOrderByIdAsc(de.topicelite.admin_panel.services.plane.PlaneMappingService.AUDIT_SUBJECT).size)
    }

    @Test
    fun `Discord templates are checked, stored, reset and audited per language`() {
        val settings = mock(SettingsService::class.java)
        org.mockito.Mockito.`when`(settings.find(de.topicelite.admin_panel.settings.LanguageSettings.DEFAULT_LANGUAGE)).thenReturn("de")
        val service = de.topicelite.admin_panel.discord.templates.DiscordTemplateService(
            storedTemplateRepository, auditRepository, mock(de.topicelite.admin_panel.branding.Branding::class.java),
            settings, de.topicelite.admin_panel.configs.MainConfig(), mock(DiscordGateway::class.java),
        )
        val kind = de.topicelite.admin_panel.discord.templates.DiscordMessageKind.PLAYER_WARNED
        val german = de.topicelite.admin_panel.i18n.PanelLanguage.GERMAN
        val english = de.topicelite.admin_panel.i18n.PanelLanguage.ENGLISH
        val key = { language: de.topicelite.admin_panel.i18n.PanelLanguage ->
            de.topicelite.admin_panel.discord.templates.StoredMessageTemplate.Key(kind.name, language.tag)
        }

        val problems = service.save(kind, german, kind.defaults(german).copy(title = "{nope}"), "Admin")
        assertEquals(listOf("Unbekannte Platzhalter: {nope}"), problems.map { de.topicelite.admin_panel.i18n.TestMessages.german(it) })
        assertTrue(service.save(kind, german, kind.defaults(german).copy(title = "Verwarnt: {player.name}", color = "#123ABC"), "Admin").isEmpty())
        assertTrue(service.save(kind, english, kind.defaults(english).copy(title = "Warned: {player.name}"), "Admin").isEmpty())
        entityManager.flush()
        entityManager.clear()

        // One row per kind and language; the system language (German) decides what is sent
        val stored = storedTemplateRepository.findById(key(german)).orElseThrow()
        assertEquals("Verwarnt: {player.name}" to "#123abc", stored.title to stored.color)
        assertEquals(kind.defaults(german).description, stored.description)
        assertEquals("Warned: {player.name}", storedTemplateRepository.findById(key(english)).orElseThrow().title)
        assertEquals("Verwarnt: Spieler", service.render(kind, mapOf("player.name" to "Spieler")).title)
        assertEquals(listOf(english, german), service.customizedLanguages(kind))

        service.reset(kind, german, "Admin")
        entityManager.flush()
        assertFalse(storedTemplateRepository.existsById(key(german)))
        assertTrue(storedTemplateRepository.existsById(key(english)), "the other language keeps its text")
        assertEquals(kind.defaults(german), service.template(kind, german))
        val audit = auditRepository.findAllBySubjectOrderByIdAsc("${kind.name}:de")
        assertEquals(listOf(AuditKind.DISCORD_TEMPLATE, AuditKind.DISCORD_TEMPLATE), audit.map { it.kind })
        // Labels are tokens, shown in the reader's language
        assertEquals(StoredText.of("stored.template.title") + ": Verwarnt: {player.name}\n" + StoredText.of("stored.template.color") + ": #123abc", audit.first().newValue)
        assertEquals(StoredText.of("stored.template.title") + ": Spieler verwarnt\n" + StoredText.of("stored.template.color") + ": #e69138", audit.first().oldValue)
        assertEquals(1, auditRepository.findAllBySubjectOrderByIdAsc("${kind.name}:en").size)
    }

    @Test
    fun `seed data is present`() {
        assertEquals(listOf("/docs"), quickLinkRepository.findAll().map { it.url })
        // Start data of script modules comes from their own changelogs.
        assertTrue(aceTemplateRepository.findAll().none { it.ace.isBlank() })
    }

    @Test
    fun `Spring Session stores and loads a session`() {
        // JdbcSession is package-private, hence through the interface.
        @Suppress("UNCHECKED_CAST")
        val repository = JdbcIndexedSessionRepository(JdbcTemplate(dataSource), TransactionTemplate(transactionManager))
            as SessionRepository<Session>
        val session = repository.createSession()
        session.setAttribute("panel", "ok")
        repository.save(session)
        assertEquals("ok", repository.findById(session.id)?.getAttribute<String>("panel"))
    }

    @Test
    fun `sanction queries run`() {
        val affected = persist(User(username = "Betroffen", discordIdLong = 123456789012345678L))
        val from = persist(User(username = "Team", discordIdLong = 42L))
        persist(UserWarn(affectedUser = affected, fromUser = from, reason = "Test", revoked = true, revokedBy = from, revokedDateTime = LocalDateTime.now()))
        persist(UserNote(affectedUser = affected, fromUser = from, note = "Notiz"))
        entityManager.flush()

        val sanctions = SanctionRepository(JdbcTemplate(dataSource))
        val all = sanctions.findAllPaged(0, 50)
        assertEquals(3, all.size) // warning, revocation, note
        assertEquals("123456789012345678", all.first { it.type == "WARN" }.affectedUserDiscordId)
        assertEquals(3, sanctions.countAll())
        assertEquals(2, sanctions.findWarnsPaged(0, 10).size)
        assertEquals(1, sanctions.findNotesPaged(0, 10).size)
        assertEquals(2, sanctions.countWarns())
        assertEquals(1, sanctions.countNotes())
        sanctions.findTempBansPaged(0, 10)
        sanctions.findBansPaged(0, 10)
        sanctions.findObservationsPaged(0, 10)
        sanctions.findImmigrationPaged(0, 10)
        sanctions.findDiscordPaged(0, 10)
        sanctions.countTempBans(); sanctions.countBans(); sanctions.countObservations()
        sanctions.countDiscord(); sanctions.countImmigration()
    }

    @Test
    fun `FiveM user search and numeric sort run`() {
        val user = persist(User(username = "Spieler", discordIdLong = 7L))
        persist(
            FiveMUser(user = user, activeId = "12").apply {
                fivemUserNames += "Max Mustermann"
                licenses1Ids += "license:abc123"
            }
        )
        persist(FiveMUser(user = persist(User(username = "Ohne Id", discordIdLong = 8L)), activeId = ""))
        entityManager.flush()
        entityManager.clear()

        assertEquals(listOf(user.id), fiveMUserRepository.searchUserIdsByIdentifier("muster", "abc"))
        assertEquals(listOf(user.id), fiveMUserRepository.findUserIdsByLicenseIds(listOf("license:abc123")))
        val sorted = fiveMUserRepository.findAll(Sort.by(Sort.Order.asc("activeIdNumeric")))
        assertEquals(2, sorted.size)
        assertNotNull(sorted.first { it.activeId == "12" }.activeIdNumeric)
    }

    // ── Settings core ────────────────────────────────────────────────────────────────────────

    private val testKey = Base64.getEncoder().encodeToString(ByteArray(32) { 7 })
    private val events = mutableListOf<Any>()

    private fun settingsService(env: MockEnvironment = MockEnvironment(), key: String = testKey) =
        SettingsService(panelSettingRepository, auditRepository, SecretCipher.fromBase64(key), { events += it }, env)

    @Test
    fun `secret settings are stored encrypted and audited without value`() {
        val service = settingsService()
        assertNull(service.update(DiscordSettings.BOT_TOKEN, "s3cret", "Tester"))
        entityManager.flush()

        val row = panelSettingRepository.findById(DiscordSettings.BOT_TOKEN.key).orElseThrow()
        assertTrue(row.secret)
        assertTrue(row.value!!.startsWith("v1:"))
        assertFalse(row.value!!.contains("s3cret"))
        assertEquals("s3cret", settingsService().text(DiscordSettings.BOT_TOKEN))
        assertNull(service.view(DiscordSettings.BOT_TOKEN).displayValue)

        val audit = auditRepository.findAllBySubjectOrderByIdAsc(DiscordSettings.BOT_TOKEN.key).single()
        assertNull(audit.oldValue)
        assertEquals(SettingsService.SECRET_CHANGED, audit.newValue)
        assertEquals("Tester", audit.changedBy)
        assertEquals(SettingChangedEvent(DiscordSettings.BOT_TOKEN.key, Applies.RECONNECT, true), events.single())
    }

    @Test
    fun `secret with a wrong key reads as unset`() {
        settingsService().update(LoginSettings.DISCORD_CLIENT_SECRET, "abc", "Tester")
        entityManager.flush()
        val otherKey = Base64.getEncoder().encodeToString(ByteArray(32) { 9 })
        assertFalse(settingsService(key = otherKey).isSet(LoginSettings.DISCORD_CLIENT_SECRET))
    }

    @Test
    fun `normal settings are audited with old and new value and validated`() {
        val service = settingsService()
        service.update(BrandingSettings.PANEL_NAME, "Panel 1", "A")
        service.update(BrandingSettings.PANEL_NAME, "Panel 1", "A") // unchanged: no second line
        service.update(BrandingSettings.PANEL_NAME, "Panel 2", "B")
        assertNotNull(service.update(DiscordSettings.GUILD_ID, "abc", "B"))
        service.update(BrandingSettings.PANEL_NAME, "", "C") // clears
        entityManager.flush()

        val audit = auditRepository.findAllBySubjectOrderByIdAsc(BrandingSettings.PANEL_NAME.key)
        assertEquals(listOf(null to "Panel 1", "Panel 1" to "Panel 2", "Panel 2" to null), audit.map { it.oldValue to it.newValue })
        assertEquals("TE Admin Panel", service.get(BrandingSettings.PANEL_NAME))
        assertFalse(panelSettingRepository.existsById(BrandingSettings.PANEL_NAME.key))
    }

    @Test
    fun `environment pre-fills an empty database and the database wins afterwards`() {
        val env = MockEnvironment()
            .withProperty("PANEL_SETTING_GENERAL_PANEL_NAME", "from-env")
            .withProperty("PANEL_SETTING_DISCORD_BOT_TOKEN", "env-pw")
        settingsService(env).seedFromEnvironment()
        entityManager.flush()
        assertEquals("from-env", settingsService().text(BrandingSettings.PANEL_NAME))
        assertEquals("env-pw", settingsService().text(DiscordSettings.BOT_TOKEN))
        assertEquals(StoredText.of("stored.setting.env-actor", "PANEL_SETTING_GENERAL_PANEL_NAME"), settingsService().view(BrandingSettings.PANEL_NAME).updatedBy)

        settingsService().update(BrandingSettings.PANEL_NAME, "from-ui", "Admin")
        entityManager.flush()
        settingsService(MockEnvironment().withProperty("PANEL_SETTING_GENERAL_PANEL_NAME", "changed-env")).seedFromEnvironment()
        entityManager.flush()
        assertEquals("from-ui", settingsService().text(BrandingSettings.PANEL_NAME))
    }

    @Test
    fun `invalid environment value is ignored`() {
        settingsService(MockEnvironment().withProperty("PANEL_SETTING_DISCORD_GUILD_ID", "nope")).seedFromEnvironment()
        entityManager.flush()
        assertFalse(panelSettingRepository.existsById(DiscordSettings.GUILD_ID.key))
    }

    // ── Module core ──────────────────────────────────────────────────────────────────────────

    private fun moduleService() = ModuleService(moduleStateRepository, auditRepository) { events += it }

    @Test
    fun `modules are on by default and switch off with audit and event`() {
        val modules = moduleService()
        assertTrue(modules.isEnabled("livemap"))
        assertNull(modules.setEnabled("livemap", false, "Admin"))
        entityManager.flush()

        assertFalse(moduleService().isEnabled("livemap"))
        val audit = auditRepository.findAllBySubjectOrderByIdAsc("livemap").single()
        assertEquals(AuditKind.MODULE, audit.kind)
        assertEquals(StoredText.onOff(true) to StoredText.onOff(false), audit.oldValue to audit.newValue)
        assertEquals(ModuleToggledEvent("livemap", false), events.single())
    }

    @Test
    fun `modules for an extra script are off on a new installation`() {
        val modules = moduleService()
        assertFalse(modules.isEnabled("immigration"))
        assertFalse(modules.isEnabled("multijob"))
        assertTrue(ModuleRegistry.modules.filter { it.script != null }.none { it.enabledByDefault })
    }

    @Test
    fun `core modules and modules others depend on cannot be switched off`() {
        val modules = moduleService()
        assertNotNull(modules.setEnabled("users", false, "Admin"))
        assertTrue(modules.isEnabled("users"))

        // ticket-form and ingame-reports require tickets
        assertTrue(PanelModules.TICKET_FORM.labelMessage in modules.blockReason(PanelModules.TICKETS)!!.args.single() as List<*>)
        assertNotNull(modules.setEnabled("tickets", false, "Admin"))
        assertNull(modules.setEnabled("ticket-form", false, "Admin"))
        assertNull(modules.setEnabled("ingame-reports", false, "Admin"))
        assertNull(modules.setEnabled("tickets", false, "Admin"))

        // and back: ticket-form needs tickets first
        assertEquals(
            de.topicelite.admin_panel.i18n.UiMessage("module.block.needs-first", listOf(PanelModules.TICKETS.labelMessage)),
            modules.blockReason(PanelModules.TICKET_FORM),
        )
        assertNotNull(modules.setEnabled("ticket-form", true, "Admin"))
        assertNull(modules.setEnabled("tickets", true, "Admin"))
        assertNull(modules.setEnabled("ticket-form", true, "Admin"))
    }

    @Test
    fun `guard answers routes of switched-off modules with 404, also under api v1`() {
        val modules = moduleService()
        val guard = ModuleGuardInterceptor(modules)
        fun status(path: String): Int {
            val response = MockHttpServletResponse()
            guard.preHandle(MockHttpServletRequest("GET", path), response, Any())
            return response.status
        }
        assertEquals(200, status("/fivem/items"))
        modules.setEnabled("inventory", false, "Admin")
        assertEquals(404, status("/fivem/items"))
        assertEquals(404, status("/fivem/items/12/edit"))
        assertEquals(404, status("/api/v1/items/burger"))
        assertEquals(200, status("/livemap"))
        assertEquals(200, status("/api/v1/deploy-requests"))

        modules.setEnabled("api-tokens", false, "Admin")
        assertEquals(404, status("/api/v1/deploy-requests"))
        assertEquals(404, status("/profile/api-tokens"))
        assertEquals(200, status("/dashboard"))
    }

    @Test
    fun `rights and scopes of switched-off modules are hidden`() {
        val modules = moduleService()
        val restart = ModuleRegistry.findPermission("canRestartTestServer")!!
        val livemap = ModuleRegistry.findPermission("canViewLiveMap")!!

        assertTrue(modules.isScopeAvailable(ApiTokenScope.ITEMS_READ))
        modules.setEnabled("livemap", false, "Admin")
        modules.setEnabled("inventory", false, "Admin")
        assertFalse(livemap in modules.visiblePermissions())
        // belongs to inventory and txadmin: stays while txadmin is on
        assertTrue(modules.isPermissionVisible(restart))
        assertFalse(modules.isScopeAvailable(ApiTokenScope.ITEMS_READ))
        assertTrue(modules.isScopeAvailable(ApiTokenScope.DEPLOY_CREATE))

        modules.setEnabled("maintenance", false, "Admin") // requires txadmin
        modules.setEnabled("txadmin-configs", false, "Admin")
        modules.setEnabled("txadmin", false, "Admin")
        assertFalse(modules.isPermissionVisible(restart))

        modules.setEnabled("api-tokens", false, "Admin")
        assertTrue(ApiTokenScope.entries.none { modules.isScopeAvailable(it) })

        // team page: IC tabs and "create IC user" follow the module ic-menu
        assertTrue(modules.isRightShown("canManageIcRights"))
        modules.setEnabled("ic-menu", false, "Admin")
        assertFalse(modules.isRightShown("canManageIcRights"))
        assertFalse(modules.isRightShown("canManageFivemRights"))
        assertTrue(modules.isRightShown("noSuchRight"))
    }

    // ── Setup and owners ─────────────────────────────────────────────────────────────────────

    @Test
    fun `setup codes store only the hash and the newest row is the open flow`() {
        val now = LocalDateTime.of(2026, 12, 1, 10, 0)
        setupCodeRepository.save(SetupCode(SetupPurpose.SETUP, SetupService.hash("AAAA"), now, now.plusHours(24),
            invalidatedAt = now))
        setupCodeRepository.save(SetupCode(SetupPurpose.RECOVERY, SetupService.hash("BBBB"), now, now.plusHours(24)))
        entityManager.flush()
        entityManager.clear()

        val newest = setupCodeRepository.findFirstByOrderByIdDesc()!!
        assertEquals(SetupPurpose.RECOVERY, newest.purpose)
        assertEquals(64, newest.codeHash.length)
        assertTrue(newest.open)
    }

    @Test
    fun `rights of script modules of users and tool groups share module_permission`() {
        val group = persist(de.topicelite.admin_panel.entities.ToolPermissionGroup(name = "Module group").apply { moduleRights.add("canGroupThing") })
        val user = persist(User(username = "Module user", discordIdLong = 33L))
        val webUser = persist(WebUser(user = user, toolPermissionGroup = group).apply { permissions.moduleRights.addAll(setOf("canA", "canB")) })
        entityManager.flush()
        entityManager.clear()

        val jdbc = JdbcTemplate(dataSource)
        assertEquals(3L, jdbc.queryForObject("SELECT COUNT(*) FROM module_permission", Long::class.javaObjectType))
        assertEquals(1L, jdbc.queryForObject(
            "SELECT COUNT(*) FROM module_permission WHERE tool_permission_group_id = ? AND web_user_permissions_id IS NULL",
            Long::class.javaObjectType, group.id))

        val loaded = entityManager.find(WebUser::class.java, webUser.id)
        assertEquals(setOf("canA", "canB"), loaded.permissions.moduleRights)
        assertEquals(setOf("canGroupThing"), loaded.toolPermissionGroup!!.moduleRights)
        val effective = loaded.effectivePermissions()
        assertTrue(effective.has("canA") && effective.has("canGroupThing"))

        // removing a user right leaves the group's row alone
        loaded.permissions.moduleRights.remove("canA")
        entityManager.flush()
        entityManager.clear()
        assertEquals(setOf("canB"), entityManager.find(WebUser::class.java, webUser.id).permissions.moduleRights)
        assertEquals(setOf("canGroupThing"), toolGroupRepository.findById(group.id!!).get().moduleRights)
    }

    @Test
    fun `admin flag is stored in the column administrator, owners never`() {
        val user = persist(User(username = "Admin", discordIdLong = 31L))
        persist(WebUser(user = user, administratorGranted = true))
        entityManager.flush()
        assertEquals(1L, JdbcTemplate(dataSource).queryForObject(
            "SELECT COUNT(*) FROM web_user WHERE administrator = ?", Long::class.javaObjectType, true))
    }

    @Test
    fun `Discord bindings are stored, replaced and audited`() {
        val user = persist(User(username = "Team", discordIdLong = 32L))
        persist(WebUser(user = user, discordRoles = mutableSetOf(TEAM_ROLE_ID)))
        val service = bindingService()
        service.replace(
            mapOf(RoleBindingPurpose.TEAM to listOf(TEAM_ROLE_ID, 11L)),
            mapOf(ChannelBindingEvent.CHANGELOG to listOf(20L)), "Admin",
        )
        service.replace(mapOf(RoleBindingPurpose.TEAM to listOf(TEAM_ROLE_ID)), emptyMap(), "Admin")
        entityManager.flush()

        assertEquals(setOf(TEAM_ROLE_ID), bindingService().roles(RoleBindingPurpose.TEAM))
        assertEquals(20L, bindingService().channel(ChannelBindingEvent.CHANGELOG))
        val audit = auditRepository.findAllBySubjectOrderByIdAsc("role:TEAM")
        assertEquals(listOf(AuditKind.DISCORD, AuditKind.DISCORD), audit.map { it.kind })
        assertEquals("$TEAM_ROLE_ID, 11" to "$TEAM_ROLE_ID", audit.last().let { it.oldValue to it.newValue })
        assertEquals(listOf(TEAM_ROLE_ID), JdbcTemplate(dataSource).queryForList(
            "SELECT discord_role_id FROM web_user_discord_roles", Long::class.javaObjectType))
    }

    private fun bindingService() = DiscordBindingService(
        roleBindingRepository, channelBindingRepository, auditRepository, mock(DiscordGateway::class.java),
    ) { events += it }

    // ── Servers ──────────────────────────────────────────────────────────────────────────────

    private val cipher = SecretCipher.fromBase64(testKey)

    private fun serverService() = GameServerService(
        gameServerRepository, auditRepository, GameServerConnections(cipher), GameServerValidator("build/test-data"),
        { events += it }, listOf(TxAdminServerCleanup(configFileRepository, configRevisionRepository), GameServerRoleCleanup(serverRoleRepository)),
    )

    private fun GameServerService.createServer(form: GameServerForm): GameServer =
        assertIs<GameServerSaveResult.Saved>(create(form, "Tester")).server

    private fun serverAudit(subject: String) = auditRepository.findAllBySubjectOrderByIdAsc(subject).map { it.oldValue to it.newValue }

    private val liveForm = GameServerForm(
        name = "Live Server", kind = GameServerKind.LIVE, fileAccess = FileAccessType.LOCAL, resourcesPath = "/home/fivem/live/resources/",
        txAdminUrl = "http://127.0.0.1:40120/", txAdminUser = "panel", txAdminPassword = "tx-s3cret", bridgeKey = "bridge-s3cret",
        databaseHost = "db", databaseName = "fivem", databaseUser = "fivem", databasePassword = "db-s3cret",
    )

    @Test
    fun `server secrets are stored encrypted and audited without value`() {
        val server = serverService().createServer(liveForm)
        entityManager.flush()
        entityManager.clear()

        val row = JdbcTemplate(dataSource).queryForMap("SELECT * FROM game_server WHERE server_key = ?", "live-server")
        assertTrue(row["tx_admin_password_cipher"].toString().startsWith("v1:"))
        assertTrue(row.values.none { it.toString().contains("s3cret") })
        assertTrue(auditRepository.findAll().none { it.oldValue.orEmpty().contains("s3cret") || it.newValue.orEmpty().contains("s3cret") })
        assertEquals(listOf(null to SettingsService.SECRET_CHANGED), serverAudit("live-server:txadmin_password"))

        val loaded = serverService().find(ServerKey.parse("LIVE-server"))!!
        assertEquals(server, loaded)
        val connections = GameServerConnections(cipher)
        assertEquals("tx-s3cret", connections.txAdmin(loaded).password)
        assertEquals("db-s3cret", connections.database(loaded)!!.password)
        assertEquals("http://127.0.0.1:40120", loaded.txAdminUrl)
        assertEquals("/home/fivem/live/resources", loaded.resourcesPath)
        assertFalse(connections.txAdmin(loaded).toString().contains("s3cret"))
        assertEquals("", GameServerConnections(SecretCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 9 }))).txAdmin(loaded).password)
    }

    @Test
    fun `server changes are audited field by field and blank secrets stay`() {
        val service = serverService()
        val server = service.createServer(liveForm)
        val saved = assertIs<GameServerSaveResult.Saved>(service.update(server.serverKey, GameServerForm.of(server).copy(name = "Umbenannt", sortOrder = 5), "Tester"))
        entityManager.flush()
        assertEquals("live-server", saved.server.key)
        assertEquals(listOf(null to "Live Server", "Live Server" to "Umbenannt"), serverAudit("live-server:name"))
        assertEquals(listOf(null to "0", "0" to "5"), serverAudit("live-server:sortOrder"))
        assertEquals("tx-s3cret", GameServerConnections(cipher).txAdmin(saved.server).password)
        assertIs<GameServerSaveResult.Rejected>(service.update(server.serverKey, liveForm.copy(resourcesPath = "/etc/x"), "Tester"))
        assertEquals(null, service.update(ServerKey("gibt-es-nicht"), liveForm, "Tester"))
    }

    @Test
    fun `a new address neither keeps the secret nor the host key`() {
        val service = serverService()
        val form = GameServerForm(
            name = "Test", fileAccess = FileAccessType.SSH, sshHost = "192.0.2.5", sshUser = "deploy", sshKeyPath = "/ssh/key",
            resourcesPath = "/srv/fivem/resources", txAdminUrl = "http://192.0.2.5:40120", txAdminUser = "panel", txAdminPassword = "pw",
        )
        val server = service.createServer(form)
        val hostKey = HostKey.parseStored("ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIOMqqnkVzrm0SdG6UOoqKLsabgH5C9okWi0dh2l9GKJl")
        service.confirmHostKeys(server.serverKey, hostKey, "Tester")
        entityManager.flush()
        assertEquals(hostKey, GameServerConnections(cipher).ssh(service.find(ServerKey("test"))!!)!!.hostKeys)
        assertTrue(serverAudit("test:sshHostKeys").single().second!!.contains("SHA256:"))

        val moved = form.copy(sshHost = "192.0.2.6", txAdminUrl = "http://192.0.2.6:40120", txAdminPassword = "")
        val result = assertIs<GameServerSaveResult.Saved>(service.update(server.serverKey, moved, "Tester"))
        assertEquals(2, result.notes.size)
        assertEquals(null, result.server.sshHostKeys)
        assertEquals(null, result.server.txAdminPasswordCipher)
    }

    @Test
    fun `a generated bridge key is stored encrypted, audited without value and returned once`() {
        val service = serverService()
        val server = service.createServer(liveForm.copy(bridgeUrl = "http://192.0.2.7:30120/te_bridge"))
        val key = service.generateBridgeKey(server.serverKey, "Tester")!!
        entityManager.flush()
        assertTrue(Regex("[0-9a-f]{64}").matches(key))
        assertEquals(key, GameServerConnections(cipher).bridge(service.find(server.serverKey)!!).key)
        val row = JdbcTemplate(dataSource).queryForMap("SELECT * FROM game_server WHERE server_key = ?", "live-server")
        assertTrue(row.values.none { it.toString().contains(key) })
        assertTrue(auditRepository.findAll().none { it.oldValue.orEmpty().contains(key) || it.newValue.orEmpty().contains(key) })
        assertEquals(SettingsService.SECRET_MARKER to SettingsService.SECRET_CHANGED, serverAudit("live-server:bridge_key").last())
        assertTrue(key != service.generateBridgeKey(server.serverKey, "Tester"), "every key is new")
        assertEquals(null, service.generateBridgeKey(ServerKey("gibt-es-nicht"), "Tester"))
    }

    @Test
    fun `only the refused address is added to the allowed bridge senders, audited`() {
        val service = serverService()
        val server = service.createServer(liveForm.copy(bridgeUrl = "http://host.docker.internal:30120/te_bridge", bridgeAllowedSources = "10.1.0.0/24"))
        assertFalse(service.allowBridgeSource(server.serverKey, "203.0.113.9", null, "Tester"), "nothing refused, nothing to allow")
        assertFalse(service.allowBridgeSource(server.serverKey, "203.0.113.9", "172.21.0.1", "Tester"), "another address than the refused one")
        assertFalse(service.allowBridgeSource(server.serverKey, "host", "host", "Tester"), "only IP addresses")
        assertTrue(service.allowBridgeSource(server.serverKey, "172.21.0.1", "172.21.0.1", "Tester"))
        assertTrue(service.allowBridgeSource(server.serverKey, "172.21.0.1", "172.21.0.1", "Tester"), "twice stays once")
        entityManager.flush()
        assertEquals("10.1.0.0/24, 172.21.0.1", service.find(server.serverKey)!!.bridgeAllowedSources)
        assertEquals("10.1.0.0/24" to "10.1.0.0/24, 172.21.0.1", serverAudit("live-server:bridgeAllowedSources").last())
        assertIs<GameServerSaveResult.Rejected>(service.update(server.serverKey, GameServerForm.of(service.find(server.serverKey)!!).copy(bridgeAllowedSources = "0.0.0.0/0"), "Tester"))
    }

    @Test
    fun `there is exactly one primary server`() {
        val service = serverService()
        val first = service.createServer(GameServerForm(name = "Erster"))
        val second = service.createServer(GameServerForm(name = "Zweiter", primaryServer = true))
        val third = service.createServer(GameServerForm(name = "Erster!"))
        entityManager.flush()
        assertEquals("erster-2", third.key)
        assertEquals(second, service.primary())
        assertEquals(1, service.all().count { it.primaryServer })
        assertTrue(service.delete(second.serverKey, "Tester"))
        entityManager.flush()
        assertEquals(first, service.primary())
        assertEquals(GameServerChangedEvent(second.id!!, ServerKey("zweiter"), deleted = true), events.last())
    }

    @Test
    fun `deleting a server removes its configs and keeps its log`() {
        val service = serverService()
        val server = service.createServer(GameServerForm(name = "Weg"))
        val file = configFileRepository.save(TxAdminConfigFile(server = server, path = "server.cfg", discordRoleIds = mutableSetOf(1L)))
        configRevisionRepository.save(TxAdminConfigRevision(file = file, content = "x"))
        actionLogRepository.save(TxAdminActionLog(server = server, message = "ok"))
        entityManager.flush()
        assertEquals(1, actionLogRepository.findTop200ByServerIdOrderByCreatedAtDesc(server.id!!).size)
        assertEquals(file, configFileRepository.findByServerIdAndPath(server.id!!, "server.cfg"))
        entityManager.clear()

        assertTrue(service.delete(ServerKey("weg"), "Tester"))
        entityManager.flush()
        entityManager.clear()
        assertEquals(0, configFileRepository.count())
        assertEquals(0, configRevisionRepository.count())
        val log = actionLogRepository.findAll().single()
        assertEquals(null to "Weg", log.server to log.serverName)
    }

    @Test
    fun `server roles fall back to the only server of their kind and vanish with their server`() {
        val service = serverService()
        val test = service.createServer(GameServerForm(name = "Test"))
        val live = service.createServer(GameServerForm(name = "Live", kind = GameServerKind.LIVE))
        val roles = GameServerRoles(serverRoleRepository, service, auditRepository)
        assertEquals(test, roles.server(ServerRole.WORKSHOP))
        assertEquals(live, roles.server(ServerRole.DEPLOY_TARGET))

        roles.assign(ServerRole.DEPLOY_TARGET, ServerKey("test"), "Tester")
        entityManager.flush()
        entityManager.clear()
        assertEquals(test, roles.server(ServerRole.DEPLOY_TARGET))
        assertEquals(listOf<Pair<String?, String?>>(null to "Test"), serverAudit("role:DEPLOY_TARGET"))

        service.createServer(GameServerForm(name = "Test 2"))
        assertEquals(null, roles.server(ServerRole.WORKSHOP))
        assertTrue(service.delete(ServerKey("test"), "Tester"))
        entityManager.flush()
        entityManager.clear()
        assertEquals(null, roles.assigned(ServerRole.DEPLOY_TARGET))
        assertEquals(live, roles.server(ServerRole.DEPLOY_TARGET))
    }

    @Test
    fun `a deploy request keeps the names of its servers after they are deleted`() {
        val service = serverService()
        val source = service.createServer(GameServerForm(name = "Quelle"))
        val target = service.createServer(GameServerForm(name = "Ziel", kind = GameServerKind.LIVE))
        val creator = persist(WebUser(user = persist(User(username = "Dev", discordIdLong = 77L))))
        val request = deployRequestRepository.save(DeployRequest(
            createdBy = creator, filePaths = "[esx]/res", sourceServer = source, sourceServerName = source.name,
            targetServer = target, targetServerName = target.name, lastBackupLocation = "local:/srv/live/resources",
        ))
        entityManager.flush()
        entityManager.clear()
        val loaded = deployRequestRepository.findById(request.id!!).get()
        assertEquals(source to target, loaded.sourceServer to loaded.targetServer)
        entityManager.clear()

        assertTrue(service.delete(ServerKey("ziel"), "Tester"))
        entityManager.flush()
        entityManager.clear()
        val after = deployRequestRepository.findById(request.id!!).get()
        assertEquals(null to "Ziel", after.targetServer to after.targetServerName)
        assertEquals(source, after.sourceServer)
        assertEquals("local:/srv/live/resources", after.lastBackupLocation)
    }

    // ── Team actions from the game ───────────────────────────────────────

    @Test
    fun `team actions are found per web user and character, survive their server and are cleaned up`() {
        val repository = teamActionRepository
        val service = serverService()
        val server = service.createServer(GameServerForm(name = "Haupt"))
        val admin = persist(WebUser(user = persist(User(username = "Admin", discordIdLong = 123456789012345678L))))
        val now = LocalDateTime.of(2026, 12, 16, 12, 0)
        fun action(minutesAgo: Long, character: String, target: String? = null) = repository.save(
            de.topicelite.admin_panel.teamlog.TeamActions.toEntity(
                de.topicelite.admin_panel.teamlog.TeamActionReport(
                    event = "ic_admin_menu_action", category = "menu", resource = "te_staff",
                    actor = mapOf("discordId" to "123456789012345678", "characterId" to character, "serverId" to 1),
                    target = target?.let { mapOf("characterId" to it) },
                    data = mapOf("menuAction" to "heal"),
                ),
                now.minusMinutes(minutesAgo), now, server.id, server.name,
            ) { admin.id },
        )
        val old = action(60L * 24 * 200, "char1:a")
        val newer = action(5, "char1:a", target = "char2:b")
        val newest = action(1, "char2:a")
        entityManager.flush()
        entityManager.clear()

        val page = org.springframework.data.domain.PageRequest.of(0, 10)
        assertEquals(listOf(newest.id, newer.id, old.id), repository.findByWebUserIdOrderByOccurredAtDescIdDesc(admin.id!!, page).map { it.id })
        assertEquals(listOf(newer.id, old.id), repository.findByActorCharacterIdOrderByOccurredAtDescIdDesc("char1:a", page).map { it.id })
        assertEquals(listOf(newer.id), repository.findByTargetCharacterIdOrderByOccurredAtDescIdDesc("char2:b", page).map { it.id })
        assertEquals(3, repository.findByActorDiscordIdOrderByOccurredAtDescIdDesc(123456789012345678L, page).size)

        assertTrue(service.delete(ServerKey("haupt"), "Tester"))
        entityManager.flush()
        entityManager.clear()
        val kept = repository.findById(newer.id!!).get()
        assertEquals(null to "Haupt", kept.serverId to kept.serverName)

        assertEquals(1, repository.deleteOccurredBefore(now.minusDays(180)))
        entityManager.flush()
        entityManager.clear()
        assertEquals(setOf(newer.id, newest.id), repository.findAll().map { it.id }.toSet())
    }

    // ── Login providers ──────────────────────────────────────────────

    private fun loginProviderService() = de.topicelite.admin_panel.sso.LoginProviderService(
        loginProviderRepository, loginProviderGroupRepository, loginIdentityRepository, toolGroupRepository, auditRepository,
        cipher, { },
    )

    private fun keycloakForm(issuer: String = "https://sso.example.com/realms/te") = de.topicelite.admin_panel.sso.LoginProviderForm(
        name = "Keycloak", enabled = true, clientId = "te-panel", clientSecret = "s3cret", issuerUri = issuer, groupsClaim = "groups",
        teamSource = de.topicelite.admin_panel.sso.TeamSource.SSO_GROUP, teamGroup = "panel-team", groupMappings = "panel-support = Support",
    )

    @Test
    fun `login providers are stored with an encrypted secret, mappings and audit`() {
        toolGroupRepository.save(de.topicelite.admin_panel.entities.ToolPermissionGroup(name = "Support"))
        val service = loginProviderService()
        val saved = assertIs<de.topicelite.admin_panel.sso.LoginProviderSaveResult.Saved>(service.create(keycloakForm(), "Owner"))
        entityManager.flush()
        entityManager.clear()

        val provider = loginProviderRepository.findByRegistrationId("keycloak")!!
        assertEquals("s3cret", cipher.decrypt(provider.clientSecretCipher!!))
        assertEquals(listOf("panel-support" to "Support"), service.mappings(provider).map { it.groupName to it.toolGroup.name })
        val audit = auditRepository.findAll().filter { it.kind == AuditKind.LOGIN }
        assertTrue(audit.any { it.subject == "provider:keycloak:clientSecret" && it.newValue == SettingsService.SECRET_CHANGED })
        assertTrue(audit.none { (it.newValue ?: "").contains("s3cret") }, "the secret never reaches the audit log")
        assertEquals("keycloak", saved.provider.registrationId)

        val unknownGroup = service.create(keycloakForm().copy(name = "Zweiter", groupMappings = "a = Gibt es nicht"), "Owner")
        assertIs<de.topicelite.admin_panel.sso.LoginProviderSaveResult.Rejected>(unknownGroup)
    }

    @Test
    fun `a provider pointed elsewhere drops its links and its secret`() {
        val service = loginProviderService()
        service.create(keycloakForm().copy(groupMappings = ""), "Owner")
        val user = persist(User(username = "Alice", discordIdLong = 555L))
        loginIdentityRepository.save(de.topicelite.admin_panel.sso.UserLoginIdentity(user = user, provider = "keycloak", subject = "kc-1"))
        entityManager.flush()

        val result = service.update(de.topicelite.admin_panel.sso.RegistrationId("keycloak"), keycloakForm("https://other.example.com/realms/x").copy(clientSecret = "", groupMappings = ""), "Owner")
        val saved = assertIs<de.topicelite.admin_panel.sso.LoginProviderSaveResult.Saved>(result)
        entityManager.flush()
        entityManager.clear()

        assertEquals(0, loginIdentityRepository.countByProvider("keycloak"))
        assertNull(loginProviderRepository.findByRegistrationId("keycloak")!!.clientSecretCipher)
        assertEquals(2, saved.notes.size)
    }

    @Test
    fun `linking against the database refuses a second identity and counts the SSO team`() {
        loginProviderService().create(keycloakForm().copy(groupMappings = ""), "Owner")
        val alice = persist(User(username = "Alice", discordIdLong = 777L))
        entityManager.flush()
        val sso = de.topicelite.admin_panel.sso.SsoLoginService(loginProviderRepository, loginProviderGroupRepository, loginIdentityRepository, auditRepository)
        fun pending(subject: String) = de.topicelite.admin_panel.sso.PendingLink(de.topicelite.admin_panel.sso.RegistrationId("keycloak"), "Keycloak", subject, null, arrayListOf("panel-team"))

        assertIs<de.topicelite.admin_panel.sso.LinkResult.Linked>(sso.completeLink(pending("kc-alice"), alice, "Alice"))
        assertEquals(
            de.topicelite.admin_panel.sso.LinkResult.Rejected(de.topicelite.admin_panel.sso.LoginError.DISCORD_TAKEN),
            sso.completeLink(pending("kc-intruder"), alice, "Alice"),
        )
        val known = sso.onProviderLogin(de.topicelite.admin_panel.sso.RegistrationId("keycloak"), mapOf("sub" to "kc-alice", "groups" to listOf("panel-team")))
        assertEquals(de.topicelite.admin_panel.discord.DiscordId(777L), assertIs<de.topicelite.admin_panel.sso.ProviderLogin.Known>(known).discordId)
        assertEquals(setOf(777L), de.topicelite.admin_panel.sso.SsoTeamMembers(loginProviderRepository, loginIdentityRepository).discordIds())
    }

    // ── Import (dataimport/): write, duplicates, undo ─────────────────────────────────────────
    @Autowired lateinit var importBatchRepository: de.topicelite.admin_panel.dataimport.ImportBatchRepository
    @Autowired lateinit var importEntryRepository: de.topicelite.admin_panel.dataimport.ImportEntryRepository
    @Autowired lateinit var txAdminAdminRepository: de.topicelite.admin_panel.dataimport.TxAdminAdminRepository
    @Autowired lateinit var userRepository: de.topicelite.admin_panel.repositories.UserRepository
    @Autowired lateinit var userBanRepository: de.topicelite.admin_panel.repositories.UserBanRepository
    @Autowired lateinit var userTempBanRepository: de.topicelite.admin_panel.repositories.UserTempBanRepository
    @Autowired lateinit var userWarnRepository: de.topicelite.admin_panel.repositories.UserWarnRepository
    @Autowired lateinit var userNoteRepository: de.topicelite.admin_panel.repositories.UserNoteRepository
    @Autowired lateinit var userDiscordSanctionRepository: de.topicelite.admin_panel.repositories.UserDiscordSanctionRepository

    private fun importWriter() = de.topicelite.admin_panel.dataimport.ImportWriter(
        users = userRepository,
        players = fiveMUserRepository,
        bans = de.topicelite.admin_panel.services.database.UserBanService(
            userBanRepository, mock(de.topicelite.admin_panel.services.database.UserService::class.java),
            mock(de.topicelite.admin_panel.services.fivem.FiveMUserService::class.java), mock(de.topicelite.admin_panel.services.fivem.FiveMApiService::class.java),
            mock(de.topicelite.admin_panel.discord.services.NotificationService::class.java), mock(de.topicelite.admin_panel.services.security.SanctionRateLimiter::class.java),
            mock(de.topicelite.admin_panel.branding.Branding::class.java),
            mock(de.topicelite.admin_panel.discord.templates.DiscordTemplateService::class.java),
        ),
        tempBans = de.topicelite.admin_panel.services.database.UserTempBanService(
            userTempBanRepository, mock(de.topicelite.admin_panel.services.database.UserService::class.java),
            mock(de.topicelite.admin_panel.services.fivem.FiveMUserService::class.java), mock(de.topicelite.admin_panel.services.fivem.FiveMApiService::class.java),
            mock(de.topicelite.admin_panel.discord.services.NotificationService::class.java), mock(de.topicelite.admin_panel.services.security.SanctionRateLimiter::class.java),
            mock(de.topicelite.admin_panel.discord.templates.DiscordTemplateService::class.java),
        ),
        warns = de.topicelite.admin_panel.services.database.UserWarnService(
            userWarnRepository, mock(de.topicelite.admin_panel.discord.services.NotificationService::class.java),
            mock(de.topicelite.admin_panel.services.security.SanctionRateLimiter::class.java),
        ),
        notes = de.topicelite.admin_panel.services.database.UserNoteService(userNoteRepository, entityManager),
        discordSanctions = mock(de.topicelite.admin_panel.discord.services.DiscordSanctionService::class.java),
        txAdminAdmins = txAdminAdminRepository,
        entries = importEntryRepository,
        batches = importBatchRepository,
    )

    @Test
    fun `an import writes with its ledger, skips duplicates and is undone completely`() {
        val source = de.topicelite.admin_panel.dataimport.ImportSource.TXADMIN
        val outcome = de.topicelite.admin_panel.dataimport.RecordOutcome.NEW
        val now = LocalDateTime.of(2026, 12, 2, 12, 0)
        val issuer = persist(User(username = "Admin", discordIdLong = 1L))
        val anna = persist(User(username = "Anna", discordIdLong = 100000000000000001L))
        persist(FiveMUser(user = anna, licenses1Ids = mutableSetOf("license:aaa111")))
        txAdminAdminRepository.save(de.topicelite.admin_panel.dataimport.TxAdminAdmin("Mod Max", 1L))
        val records = de.topicelite.admin_panel.dataimport.TxAdminFiles.readPlayersDb(javaClass.getResourceAsStream("/dataimport/playersDB.json")!!.readBytes())
        val options = de.topicelite.admin_panel.dataimport.ImportOptions(kinds = de.topicelite.admin_panel.dataimport.ImportKind.entries.toSet(), reasonPrefix = "[Import txAdmin]")
        val lookup = de.topicelite.admin_panel.dataimport.ImportLookup(entityManager, importEntryRepository)
        val writer = importWriter()
        fun importOnce(): Map<de.topicelite.admin_panel.dataimport.RecordOutcome, Int> {
            val batch = importBatchRepository.save(de.topicelite.admin_panel.dataimport.ImportBatch(source = source, label = "Test"))
            val state = de.topicelite.admin_panel.dataimport.ImportRun(batch.id!!, source, options, issuer.id!!, lookup.identityIndex(), lookup.knownEntries(source), now)
            val outcomes = records.map { writer.write(state, it) }.groupingBy { it }.eachCount()
            entityManager.flush()
            entityManager.clear()
            return outcomes
        }

        val first = importOnce()
        assertEquals(4, first[outcome], "Clara, Anna's note, the ban, the temporary ban")
        assertEquals(1, userBanRepository.count())
        assertEquals(1, userTempBanRepository.count())
        assertEquals(0, userWarnRepository.count(), "Bernd has no Discord id, the other license is unknown")
        val ban = userBanRepository.findAll().single()
        assertEquals("BBBB-0001", ban.txAdminId)
        assertEquals(1L, userRepository.findById(ban.fromUser!!.id!!).get().discordIdLong, "author mapped through admins.json")
        assertTrue(ban.reason!!.startsWith("[Import txAdmin] Cheating"))
        val clara = userRepository.findByDiscordIdLong(100000000000000003L).orElseThrow()
        assertTrue(userTempBanRepository.findAll().single().revoked)
        val annaPlayer = fiveMUserRepository.findByUserId(anna.id!!)!!
        assertTrue("steam:110000100000001" in annaPlayer.steamIds, "missing identifier added to the known player")
        assertEquals(600L, annaPlayer.playTime)

        val second = importOnce()
        assertEquals(null, second[outcome], "nothing twice")
        assertEquals(1, userBanRepository.count())

        val firstBatch = importBatchRepository.findAll().minBy { it.id!! }
        val undo = de.topicelite.admin_panel.dataimport.ImportUndo(
            userRepository, fiveMUserRepository, userBanRepository, userTempBanRepository, userWarnRepository, userNoteRepository,
            userDiscordSanctionRepository, entityManager,
        )
        val order = listOf("DISCORD_SANCTION", "NOTE", "WARN", "TEMP_BAN", "BAN", "IDENTIFIER", "FIVEM_USER", "USER")
        importEntryRepository.findByBatchIdOrderByIdDesc(firstBatch.id!!).sortedBy { order.indexOf(it.kind.name) }.forEach {
            assertEquals(null, undo.undo(it).kept, "${it.kind} ${it.entityId}")
        }
        entityManager.clear()
        assertEquals(0, userBanRepository.count())
        assertEquals(0, userTempBanRepository.count())
        assertEquals(0, userNoteRepository.count())
        assertFalse(userRepository.existsById(clara.id!!), "player created by the import is gone")
        assertTrue(userRepository.existsById(anna.id!!), "player that existed before stays")
        assertFalse("steam:110000100000001" in fiveMUserRepository.findByUserId(anna.id!!)!!.steamIds, "added identifier removed")
        assertTrue("license:aaa111" in fiveMUserRepository.findByUserId(anna.id!!)!!.licenses1Ids)
    }

    @Test
    fun `an import keeps two players with a shared fivem id apart`() {
        val source = de.topicelite.admin_panel.dataimport.ImportSource.TXADMIN
        val issuer = persist(User(username = "Admin", discordIdLong = 1L))
        val player = de.topicelite.admin_panel.dataimport.ImportKind.PLAYER
        val records = listOf(
            de.topicelite.admin_panel.dataimport.ImportRecord(player, "player:p1", listOf("license:p1", "discord:200000000000000001", "fivem:42"), playerName = "First"),
            de.topicelite.admin_panel.dataimport.ImportRecord(player, "player:p2", listOf("license:p2", "discord:200000000000000002", "fivem:42", "fivem:43"), playerName = "Second"),
            de.topicelite.admin_panel.dataimport.ImportRecord(de.topicelite.admin_panel.dataimport.ImportKind.WARN, "W-1", listOf("fivem:42"), reason = "shared only"),
        )
        val options = de.topicelite.admin_panel.dataimport.ImportOptions(kinds = de.topicelite.admin_panel.dataimport.ImportKind.entries.toSet())
        val lookup = de.topicelite.admin_panel.dataimport.ImportLookup(entityManager, importEntryRepository)
        val batch = importBatchRepository.save(de.topicelite.admin_panel.dataimport.ImportBatch(source = source, label = "Test"))
        val run = de.topicelite.admin_panel.dataimport.ImportRun(
            batch.id!!, source, options, issuer.id!!, lookup.identityIndex(), lookup.knownEntries(source), LocalDateTime.of(2026, 12, 14, 12, 0),
        )

        val outcomes = records.map { importWriter().write(run, it) }
        entityManager.flush()
        entityManager.clear()

        assertEquals(listOf("NEW", "NEW", "CONFLICT"), outcomes.map { it.name })
        val first = fiveMUserRepository.findByUserId(userRepository.findByDiscordIdLong(200000000000000001L).orElseThrow().id!!)!!
        val second = fiveMUserRepository.findByUserId(userRepository.findByDiscordIdLong(200000000000000002L).orElseThrow().id!!)!!
        assertEquals(setOf("First"), first.fivemUserNames, "no second name in the first player's file")
        assertEquals(setOf("license:p2"), second.licenses1Ids)
        assertEquals(0, userWarnRepository.count(), "a warning on the shared id alone is not put on either player")
    }

    @Test
    fun `an imported temporary ban keeps its anti-cheat id and lifting it sends the unban`() {
        val source = de.topicelite.admin_panel.dataimport.ImportSource.FILE
        val issuer = persist(User(username = "Admin", discordIdLong = 1L))
        val records = listOf(
            de.topicelite.admin_panel.dataimport.ImportRecord(
                de.topicelite.admin_panel.dataimport.ImportKind.TEMP_BAN, "oldac:1", listOf("discord:300000000000000001"),
                reason = "Cheating", expiresAt = LocalDateTime.of(2027, 1, 1, 0, 0), antiCheatId = "4711",
            ),
            de.topicelite.admin_panel.dataimport.ImportRecord(
                de.topicelite.admin_panel.dataimport.ImportKind.BAN, "oldac:2", listOf("license:unknown2"), playerName = "Nobody", reason = "x",
            ),
        )
        val options = de.topicelite.admin_panel.dataimport.ImportOptions(kinds = de.topicelite.admin_panel.dataimport.ImportKind.entries.toSet())
        val lookup = de.topicelite.admin_panel.dataimport.ImportLookup(entityManager, importEntryRepository)
        val batch = importBatchRepository.save(de.topicelite.admin_panel.dataimport.ImportBatch(source = source, label = "Test"))
        val run = de.topicelite.admin_panel.dataimport.ImportRun(
            batch.id!!, source, options, issuer.id!!, lookup.identityIndex(), lookup.knownEntries(source), LocalDateTime.of(2026, 12, 15, 12, 0),
        )

        val outcomes = records.map { importWriter().write(run, it) }
        entityManager.flush()
        entityManager.clear()

        assertEquals(listOf("NEW", "UNMATCHED"), outcomes.map { it.name })
        assertTrue(run.messages.any { "import.log.unmatched" in it && "oldac:2" in it && "license:unknown2" in it }, "the unmatched row is named in the log")
        val tempBan = userTempBanRepository.findAll().single()
        assertEquals("4711", tempBan.antiCheatId)

        val api = mock(de.topicelite.admin_panel.services.fivem.FiveMApiService::class.java)
        org.mockito.Mockito.`when`(api.postAntiCheatUnban("4711", "Appeal"))
            .thenReturn(de.topicelite.admin_panel.services.fivem.FiveMApiService.AntiCheatUnbanResult(de.topicelite.admin_panel.enums.AntiCheatUnbanStatus.OK))
        val tempBans = de.topicelite.admin_panel.services.database.UserTempBanService(
            userTempBanRepository, mock(de.topicelite.admin_panel.services.database.UserService::class.java),
            mock(de.topicelite.admin_panel.services.fivem.FiveMUserService::class.java), api,
            mock(de.topicelite.admin_panel.discord.services.NotificationService::class.java), mock(de.topicelite.admin_panel.services.security.SanctionRateLimiter::class.java),
            mock(de.topicelite.admin_panel.discord.templates.DiscordTemplateService::class.java),
        )
        assertTrue(tempBans.revokeTempBan(tempBan.id!!, userRepository.findById(issuer.id!!).orElseThrow(), "Appeal"))
        org.mockito.Mockito.verify(api).postAntiCheatUnban("4711", "Appeal")
        entityManager.flush()
        entityManager.clear()
        val lifted = userTempBanRepository.findById(tempBan.id!!).orElseThrow()
        assertTrue(lifted.revoked)
        assertEquals(de.topicelite.admin_panel.enums.AntiCheatUnbanStatus.OK, lifted.antiCheatUnbanStatus)
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    fun `the server file lock admits one writer per server across two panels`() {
        val one = de.topicelite.admin_panel.gameserver.DatabaseServerFileLocks(dataSource)
        val other = de.topicelite.admin_panel.gameserver.DatabaseServerFileLocks(dataSource)
        val server = GameServer(key = "lock", name = "Lock", id = 4242)
        val elsewhere = GameServer(key = "lock2", name = "Lock 2", id = 4243)
        val purpose = de.topicelite.admin_panel.gameserver.ServerFileLocks.Purpose.RESOURCE_UPDATE
        val inside = one.hold(server, purpose, "update te_bridge") {
            val busy = kotlin.test.assertFailsWith<de.topicelite.admin_panel.gameserver.ServerBusyException> {
                other.hold(server, de.topicelite.admin_panel.gameserver.ServerFileLocks.Purpose.DEPLOY, "deploy #1") { }
            }
            assertTrue(busy.holder.contains("update te_bridge"), busy.holder)
            other.hold(elsewhere, purpose, "update te_staff") { "parallel" }
        }
        assertEquals("parallel", inside)
        assertEquals("free", other.hold(server, purpose, "next") { "free" })
        JdbcTemplate(dataSource).update(
            "INSERT INTO server_file_lock (server_id, purpose, holder, instance_id, token, acquired_at, expires_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            4242L, "DEPLOY", "crashed", "gone", "t", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 5),
        )
        assertEquals("taken over", one.hold(server, purpose, "after a crash") { "taken over" })
        assertEquals(0, JdbcTemplate(dataSource).queryForObject("SELECT COUNT(*) FROM server_file_lock", Int::class.java))
    }

    @Test
    fun `resource updates keep their plan, log and status`() {
        val repo = resourceUpdateRepository
        val run = repo.save(de.topicelite.admin_panel.entities.ResourceUpdateRun(
            serverName = "Test", resource = "te_bridge", toVersion = "1.3.0", repo = "TopicElite/te-admin-panel", releaseTag = "v1.3.0",
            status = de.topicelite.admin_panel.entities.ResourceUpdateStatus.WAITING_FOR_RESTART, plan = "{\"files\":[]}", log = "x".repeat(70_000),
            restartMode = de.topicelite.admin_panel.entities.ResourceRestartMode.NEXT_RESTART,
        ))
        entityManager.flush()
        entityManager.clear()
        val loaded = repo.findById(run.id!!).orElseThrow()
        assertEquals(de.topicelite.admin_panel.entities.ResourceUpdateStatus.WAITING_FOR_RESTART, loaded.status)
        assertEquals(70_000, loaded.log!!.length)
        assertEquals(listOf(run.id), repo.findAllByStatusIn(listOf(de.topicelite.admin_panel.entities.ResourceUpdateStatus.WAITING_FOR_RESTART)).map { it.id })
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    fun `the backup before a panel update restores every row`() {
        val jdbc = JdbcTemplate(dataSource)
        jdbc.update("INSERT INTO panel_setting (setting_key, setting_value, secret, updated_at) VALUES (?, ?, ?, ?)", "backup.test", "it's \"quoted\"\nline", false, LocalDateTime.of(2026, 12, 21, 12, 0))
        val backup = de.topicelite.admin_panel.services.update.PanelDatabaseBackup(dataSource)
        val file = java.nio.file.Files.createTempDirectory("panel-backup").resolve("backup.sql.gz")
        val result = backup.write(file)
        assertTrue(result.tables > 10)
        assertTrue(backup.changesets() > 0)
        val before = jdbc.queryForObject("SELECT COUNT(*) FROM panel_setting", Int::class.java)

        jdbc.update("UPDATE panel_setting SET setting_value = ? WHERE setting_key = ?", "changed", "backup.test")
        dataSource.connection.use { connection ->
            val script = java.util.zip.GZIPInputStream(java.nio.file.Files.newInputStream(file)).bufferedReader().readText()
            connection.createStatement().use { statement -> script.split(";\n").filter { it.isNotBlank() && !it.trimStart().startsWith("--") }.forEach { statement.execute(it) } }
        }
        assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM panel_setting", Int::class.java))
        assertEquals("it's \"quoted\"\nline", jdbc.queryForObject("SELECT setting_value FROM panel_setting WHERE setting_key = ?", String::class.java, "backup.test"))
        jdbc.update("DELETE FROM panel_setting WHERE setting_key = ?", "backup.test")
    }

    private fun <T : Any> persist(entity: T): T {
        entityManager.persist(entity)
        return entity
    }

    companion object {
        private const val TEAM_ROLE_ID = 10L

        fun register(registry: DynamicPropertyRegistry, db: JdbcDatabaseContainer<*>) {
            if (!db.isRunning) db.start()
            registry.add("spring.datasource.url", db::getJdbcUrl)
            registry.add("spring.datasource.username", db::getUsername)
            registry.add("spring.datasource.password", db::getPassword)
        }
    }
}
