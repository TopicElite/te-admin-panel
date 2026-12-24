package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.TestSettings
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.context.ApplicationContext
import org.springframework.mock.env.MockEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.sql.SQLException
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The panel's side of a self-update: refusals, the files it leaves for the start script, the confirmation of the next
 * start, and what a failed start records. Downloads and the database backup are replaced, background work runs in place.
 */
class PanelSelfUpdateServiceTest {
    @TempDir lateinit var temp: Path
    private val owner = WebUser(user = User(username = "Owner", discordIdLong = OWNER_ID), id = 7)
    private val admin = WebUser(user = User(username = "Admin", discordIdLong = 1L), administratorGranted = true, id = 5)
    private var exits = 0
    private var busy: String? = null
    private var offered = "1.2.1"
    private val app: Path get() = temp.resolve("app")
    private val data: Path get() = temp.resolve("data")
    private val update: Path get() = data.resolve("update")

    @BeforeEach
    fun setUp() {
        PanelOwners.install(PanelOwners(MockEnvironment().withProperty(PanelOwners.PROPERTY, "$OWNER_ID")))
        Files.createDirectories(app)
        Files.writeString(app.resolve("te-admin-panel-1.2.0.jar"), "old")
    }

    @AfterEach
    fun tearDown() = PanelOwners.install(null)

    private fun service(
        launcherVersion: String = PanelLauncher.VERSION,
        running: String = "1.2.0",
        jar: String = "te-admin-panel-1.2.0.jar",
        artifacts: ReleaseArtifacts = Artifacts(),
        values: Array<Pair<SettingKey<*>, String>> = arrayOf(UpdateCheckSettings.PANEL_MODE to UpdateCheckSettings.PANEL_MANUAL),
    ): PanelSelfUpdateService {
        val settings = TestSettings.service(*values)
        val source = ReleaseSource { ReleaseLookup.Found(LatestRelease(SemanticVersion.parse(offered)!!, "v$offered", "https://github.com/x/releases/tag/v$offered")) }
        val check = UpdateCheckService(settings, source, running).also { it.check() }
        val backup = mock(PanelDatabaseBackup::class.java)
        `when`(backup.write(org.mockito.ArgumentMatchers.any(Path::class.java) ?: Path.of("x"))).thenAnswer {
            val target = it.getArgument<Path>(0)
            Files.createDirectories(target.parent)
            Files.writeString(target, "dump")
            PanelBackupResult(target, 3, 12)
        }
        `when`(backup.changesets()).thenReturn(41)
        val launcher = PanelLauncher(launcherVersion, app.toString(), jar, PanelDataDir(data.toString()))
        return PanelSelfUpdateService(
            launcher, check, artifacts, backup, settings, mock(PanelAuditEntryRepository::class.java),
            mock(ApplicationContext::class.java), mock(DataSource::class.java), running,
        ).also { s ->
            s.background = { it() }
            s.exit = { exits++ }
            s.busy = { busy }
        }
    }

    private inner class Artifacts : ReleaseArtifacts {
        override fun fetch(repo: OfficialRepo, tag: String, file: String): VerifiedArtifact {
            assertEquals(OfficialRepo.PANEL, repo)
            assertEquals("v$offered", tag)
            val path = temp.resolve("download-$file")
            Files.writeString(path, "new $file")
            return VerifiedArtifact(path, "sha", repo, tag)
        }

        override fun cached(repo: OfficialRepo, tag: String, file: String, sha256: String): VerifiedArtifact? = null
        override fun maxBytes(): Long = 1024
    }

    private fun read(name: String): Map<String, String> = PanelUpdateFiles(update).read(update.resolve(name))

    @Test
    fun `the owner's click leaves the new JAR and the note for the start script, then exits`() {
        val service = service()
        assertTrue(service.state(owner).mayInstall)
        assertNull(service.install("1.2.1", owner))
        assertEquals("new te-admin-panel-1.2.1.jar", Files.readString(app.resolve("te-admin-panel-1.2.1.jar")))
        assertFalse(Files.exists(app.resolve("te-admin-panel-1.2.1.jar.part")))
        val pending = read("pending")
        assertEquals("te-admin-panel-1.2.1.jar", pending["target"])
        assertEquals("te-admin-panel-1.2.0.jar", pending["previous"])
        assertEquals("0", pending["attempts"])
        assertEquals("41", pending["changesets"])
        assertTrue(Files.exists(update.resolve("backup").resolve(pending.getValue("backup"))))
        assertEquals(1, exits)
    }

    @Test
    fun `refusals touch nothing`() {
        assertEquals("panel-update.error.owner", service().install("1.2.1", admin)?.key)
        assertEquals("panel-update.error.version", service().install("1.3.0", owner)?.key)
        assertEquals("panel-update.error.unavailable", service(launcherVersion = "").install("1.2.1", owner)?.key)
        assertEquals("panel-update.error.unavailable", service(values = emptyArray()).install("1.2.1", owner)?.key, "off by default")
        assertEquals("panel-update.error.fork", service(values = arrayOf(UpdateCheckSettings.PANEL_MODE to UpdateCheckSettings.PANEL_MANUAL, UpdateCheckSettings.REPOSITORY to "someone/fork")).install("1.2.1", owner)?.key)
        busy = "import"
        assertEquals(UiMessage("panel-update.error.busy", "import"), service().install("1.2.1", owner))
        assertFalse(service().state(admin).mayInstall)
        assertFalse(Files.exists(update.resolve("pending")))
        assertEquals(0, exits)
    }

    @Test
    fun `a failed download leaves the running panel as it was`() {
        val service = service(artifacts = object : ReleaseArtifacts {
            override fun fetch(repo: OfficialRepo, tag: String, file: String): VerifiedArtifact =
                throw UpdateException("no attestation", UiMessage("updates.error.attestation"))
            override fun cached(repo: OfficialRepo, tag: String, file: String, sha256: String): VerifiedArtifact? = null
            override fun maxBytes(): Long = 1024
        })
        assertNull(service.install("1.2.1", owner))
        assertEquals("updates.error.attestation", service.state(owner).problem?.key)
        assertFalse(service.state(owner).working)
        assertFalse(Files.exists(update.resolve("pending")))
        assertEquals(0, exits)
    }

    @Test
    fun `the next start confirms the update and keeps the way back`() {
        service().install("1.2.1", owner)
        Files.writeString(app.resolve("te-admin-panel-1.1.0.jar"), "older")
        service(running = "1.2.1", jar = "te-admin-panel-1.2.1.jar").confirmStart()
        assertFalse(Files.exists(update.resolve("pending")))
        assertEquals("te-admin-panel-1.2.0.jar", read("last")["previous"])
        assertTrue(Files.exists(app.resolve("te-admin-panel-1.2.0.jar")))
        assertFalse(Files.exists(app.resolve("te-admin-panel-1.1.0.jar")))
    }

    @Test
    fun `only patch releases go in on their own`() {
        val running = SemanticVersion.parse("1.2.0")!!
        assertTrue(PanelSelfUpdateService.isPatchOf(SemanticVersion.parse("1.2.3")!!, running))
        assertFalse(PanelSelfUpdateService.isPatchOf(SemanticVersion.parse("1.3.0")!!, running))
        assertFalse(PanelSelfUpdateService.isPatchOf(SemanticVersion.parse("2.0.0")!!, running))
        assertFalse(PanelSelfUpdateService.isPatchOf(SemanticVersion.parse("1.2.1-rc.1")!!, running))
    }

    @Test
    fun `a failed start records whether Liquibase changed the schema`() {
        PanelUpdateFiles(update).write(update.resolve("pending"), mapOf("target" to "te-admin-panel-1.2.1.jar", "changesets" to "41"))
        val environment = MockEnvironment()
            .withProperty("panel.launcher", PanelLauncher.VERSION)
            .withProperty("panel.launcher-jar", "te-admin-panel-1.2.1.jar")
            .withProperty("panel.data-dir", data.toString())

        LiquibaseFailureRecorder { 41 }.record(environment, IllegalStateException("wrapper", SQLException("Connection refused")))
        assertEquals("0", read("failed")["changesets"])
        assertEquals("SQLException: Connection refused", read("failed")["reason"])

        LiquibaseFailureRecorder { 43 }.record(environment, null)
        assertEquals("2", read("failed")["changesets"])

        LiquibaseFailureRecorder { throw SQLException("down") }.record(environment, null)
        assertEquals(LiquibaseFailureRecorder.UNKNOWN, read("failed")["changesets"])

        Files.delete(update.resolve("failed"))
        LiquibaseFailureRecorder { 41 }.record(MockEnvironment().withProperty("panel.data-dir", data.toString()), null)
        assertFalse(Files.exists(update.resolve("failed")), "without the start script nothing is written")
    }

    @Test
    fun `the shared state files hold one line per value and only JAR names`() {
        val files = PanelUpdateFiles(update)
        files.write(files.pending, mapOf("reason" to "two\nlines", "target" to "te-admin-panel-1.2.1.jar"))
        assertEquals("two lines", files.read(files.pending)["reason"])
        assertTrue(PanelUpdateFiles.validJar("te-admin-panel-1.2.1.jar"))
        assertTrue(PanelUpdateFiles.validJar("te-admin-panel.jar"))
        assertFalse(PanelUpdateFiles.validJar("../te-admin-panel-1.jar"))
        assertFalse(PanelUpdateFiles.validJar("te-admin-panel-1..2.jar"))
        assertFalse(PanelUpdateFiles.validJar("other.jar"))
    }

    private companion object {
        const val OWNER_ID = 900000000000000007L
    }
}
