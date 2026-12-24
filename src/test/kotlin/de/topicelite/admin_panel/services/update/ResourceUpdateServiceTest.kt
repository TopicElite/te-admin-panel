package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.entities.ResourceRestartMode
import de.topicelite.admin_panel.entities.ResourceUpdateRun
import de.topicelite.admin_panel.entities.ResourceUpdateRunRepository
import de.topicelite.admin_panel.entities.ResourceUpdateStatus
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.MemoryServerFileLocks
import de.topicelite.admin_panel.gameserver.RunningResource
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.transfer.Rsync
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategies
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SecretCipher
import de.topicelite.admin_panel.settings.TestSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyCollection
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.env.MockEnvironment
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.Optional
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The flow of one update on a local test server: plan, install with the operator's files kept, confirmation by
 * te_bridge, timeout, rollback, and the refusals before anything is touched. Background work runs in place.
 */
class ResourceUpdateServiceTest {
    @TempDir lateinit var temp: Path
    private lateinit var service: ResourceUpdateService
    private lateinit var server: GameServer
    private lateinit var archives: Map<String, Path>
    private val rows = mutableMapOf<Long, ResourceUpdateRun>()
    private val restarted = mutableListOf<String>()
    private var restartProblem: UiMessage? = null
    private var restartsAvailable = true
    private val locks = MemoryServerFileLocks()
    private val admin = WebUser(user = User(username = "Admin", discordIdLong = 1L), administratorGranted = true, id = 5)
    private val owner = WebUser(user = User(username = "Owner", discordIdLong = OWNER_ID), id = 7)
    private val testServer = GameServer(key = "test2", name = "Test 2", kind = GameServerKind.TEST, id = 2)

    private val resources: Path get() = temp.resolve("server/resources")
    private fun file(path: String): Path = resources.resolve("[te]/te_test/$path")

    @BeforeEach
    fun setUp() {
        archives = mapOf(
            "te_test-v1.0.0/te_test-1.0.0.zip" to zip("old.zip", mapOf(
                "fxmanifest.lua" to "fx_version 'cerulean'\nversion '1.0.0'\n",
                "client.lua" to "old client", "server.lua" to "old server", "gone.lua" to "removed later",
                "changed-gone.lua" to "shipped", "config.default.lua" to "defaults 1",
            )),
            "te_test-v1.1.0/te_test-1.1.0.zip" to zip("new.zip", mapOf(
                "fxmanifest.lua" to "fx_version 'cerulean'\nversion '1.1.0'\nte_update_keep { 'data/*.json' }\n",
                "client.lua" to "new client", "server.lua" to "new server", "added.lua" to "brand new",
                "config.default.lua" to "defaults 2", "config.lua" to "template", "data/prices.json" to "{}",
            )),
        )
        write("fxmanifest.lua", "fx_version 'cerulean'\nversion '1.0.0'\n")
        write("client.lua", "old client")
        write("server.lua", "my own server change")
        write("gone.lua", "removed later")
        write("changed-gone.lua", "edited by me")
        write("config.default.lua", "defaults 1")
        write("config.lua", "my settings")
        write("data/prices.json", "{\"bread\": 3}")
        write("notes.txt", "my notes")

        server = GameServer(
            key = "test", name = "Test", kind = GameServerKind.TEST, fileAccess = FileAccessType.LOCAL,
            resourcesPath = resources.toString().replace('\\', '/'), id = 1,
        )
        report("1.0.0")

        val cipher = SecretCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 1 }))
        val ssh = SshClient(KnownHostsStore(temp.resolve("data").toString()), ProcessRunner())
        val files = GameServerFiles(GameServerConnections(cipher), ssh)
        val servers = mock(GameServerService::class.java)
        `when`(servers.all()).thenAnswer { listOf(server, testServer) }
        PanelOwners.install(PanelOwners(MockEnvironment().withProperty(PanelOwners.PROPERTY, "$OWNER_ID")))
        val config = DeployConfig(PanelDataDir(temp.resolve("panel-data").toString()), TestSettings.service())
        service = ResourceUpdateService(
            servers, files, OfficialReleases(FakeIndex()), FakeArtifacts(),
            TransferStrategies(Rsync(ssh, ProcessRunner()), temp.resolve("data").toString()), locks, repository(),
            mock(PanelAuditEntryRepository::class.java), FakeRestarts(), config, "1.3.0-SNAPSHOT",
        )
        service.background = { it() }
    }

    @AfterEach
    fun tearDown() = PanelOwners.install(null)

    @Test
    fun `the plan keeps the operator's files and changes only shipped ones`() {
        val run = planned()
        assertEquals(ResourceUpdateStatus.VERIFIED, run.status)
        assertEquals("[te]/te_test", run.folder)
        val plan = ResourceUpdatePlan.fromJson(run.plan)!!
        val actions = plan.files.associate { it.path to it.action }
        assertEquals(FileAction.REPLACE, actions["client.lua"])
        assertEquals(FileAction.CONFLICT, actions["server.lua"])
        assertEquals(FileAction.CREATE, actions["added.lua"])
        assertEquals(FileAction.DELETE, actions["gone.lua"])
        assertEquals(FileAction.KEEP_CHANGED, actions["changed-gone.lua"])
        assertEquals(FileAction.KEEP_PROTECTED, actions["config.lua"])
        assertEquals(FileAction.KEEP_PROTECTED, actions["data/prices.json"])
        assertEquals(1, plan.operatorFiles)
        assertFalse(plan.withoutOld)
    }

    @Test
    fun `install writes the plan, keeps own files and waits for te_bridge`() {
        val run = planned()
        val result = service.install(run.id!!, emptySet(), ResourceRestartMode.NOW, admin)
        assertTrue(result.ok)
        assertEquals("new client", read("client.lua"))
        assertEquals("my own server change", read("server.lua"))
        assertEquals("brand new", read("added.lua"))
        assertFalse(Files.exists(file("gone.lua")))
        assertEquals("edited by me", read("changed-gone.lua"))
        assertEquals("my settings", read("config.lua"))
        assertEquals("{\"bread\": 3}", read("data/prices.json"))
        assertEquals("my notes", read("notes.txt"))
        assertEquals(listOf("te_test"), restarted)
        assertEquals(ResourceUpdateStatus.WAITING_FOR_RESTART, rows.getValue(run.id!!).status)
        assertNotNull(rows.getValue(run.id!!).backupDir)

        report("1.1.0")
        service.onServerChanged(GameServerChangedEvent(1, ServerKey("test"), false))
        assertEquals(ResourceUpdateStatus.ACTIVE, rows.getValue(run.id!!).status)
    }

    @Test
    fun `a conflict takes the new file only when chosen`() {
        val run = planned()
        service.install(run.id!!, setOf("server.lua", "config.lua"), ResourceRestartMode.NEXT_RESTART, admin)
        assertEquals("new server", read("server.lua"))
        assertEquals("my settings", read("config.lua"), "a protected file is never a choice")
        assertEquals(ResourceUpdateStatus.INSTALLED, rows.getValue(run.id!!).status)
        assertEquals(emptyList(), restarted)
    }

    @Test
    fun `a folder changed after the plan stops the install before anything is written`() {
        val run = planned()
        write("client.lua", "changed meanwhile")
        service.install(run.id!!, emptySet(), ResourceRestartMode.NOW, admin)
        assertEquals(ResourceUpdateStatus.FAILED, rows.getValue(run.id!!).status)
        assertEquals("changed meanwhile", read("client.lua"))
        assertTrue(Files.exists(file("gone.lua")))
    }

    @Test
    fun `a busy server is not written`() {
        val run = planned()
        locks.occupy(server, "deploy #3")
        service.install(run.id!!, emptySet(), ResourceRestartMode.NOW, admin)
        assertEquals(ResourceUpdateStatus.FAILED, rows.getValue(run.id!!).status)
        assertEquals("old client", read("client.lua"))
    }

    @Test
    fun `rollback puts the folder back as it was`() {
        val run = planned()
        service.install(run.id!!, setOf("server.lua"), ResourceRestartMode.NOW, admin)
        val result = service.rollBack(run.id!!, admin)
        assertTrue(result.ok, result.message.key)
        assertEquals("old client", read("client.lua"))
        assertEquals("my own server change", read("server.lua"))
        assertTrue(Files.exists(file("gone.lua")))
        assertFalse(Files.exists(file("added.lua")))
        assertEquals(ResourceUpdateStatus.ROLLED_BACK, rows.getValue(run.id!!).status)
    }

    @Test
    fun `no report of the new version in time fails the update`() {
        val run = planned()
        service.install(run.id!!, emptySet(), ResourceRestartMode.NOW, admin)
        rows.getValue(run.id!!).restartedAt = rows.getValue(run.id!!).restartedAt!!.minusMinutes(5)
        service.timeouts()
        assertEquals(ResourceUpdateStatus.FAILED, rows.getValue(run.id!!).status)
    }

    @Test
    fun `a refused restart leaves the files waiting for the next restart`() {
        restartProblem = UiMessage("txadmin.resources.unavailable")
        val run = planned()
        service.install(run.id!!, emptySet(), ResourceRestartMode.NOW, admin)
        assertEquals(ResourceUpdateStatus.INSTALLED, rows.getValue(run.id!!).status)
    }

    @Test
    fun `without the right of the server kind nothing starts`() {
        val member = WebUser(user = User(username = "Member", discordIdLong = 2L), id = 6)
        assertFalse(service.plan(server, "te_test", member).ok)
        member.permissions.canUpdateResourcesLive = true
        assertFalse(service.plan(server, "te_test", member).ok)
        member.permissions.canUpdateResourcesTest = true
        assertTrue(service.plan(server, "te_test", member).ok)
    }

    @Test
    fun `live takes over the tested update with the same archive`() {
        tested(ArtifactDownloader.sha256(archives.getValue("te_test-v1.1.0/te_test-1.1.0.zip")))
        server.kind = GameServerKind.LIVE
        val member = WebUser(user = User(username = "Member", discordIdLong = 2L), id = 6)
        member.permissions.canUpdateResourcesLive = true
        val row = service.rows(server).single()
        assertEquals(TESTED_ID, row.tested?.id)
        val result = service.plan(server, "te_test", member)
        assertTrue(result.ok, result.message.key)
        val run = rows.getValue(result.runId!!)
        assertEquals(ResourceUpdateStatus.VERIFIED, run.status)
        assertEquals(TESTED_ID, run.sourceUpdateId)
        restartsAvailable = false
        assertFalse(service.mayRestartNow(member, server))
        assertTrue(service.install(run.id!!, emptySet(), ResourceRestartMode.NEXT_RESTART, member).ok)
        assertEquals("new client", read("client.lua"))
        assertEquals(ResourceUpdateStatus.INSTALLED, rows.getValue(run.id!!).status)
        assertEquals(emptyList(), restarted)
    }

    @Test
    fun `live stops when the archive is not the tested one`() {
        tested("0".repeat(64))
        server.kind = GameServerKind.LIVE
        val result = service.plan(server, "te_test", admin)
        assertTrue(result.ok, result.message.key)
        assertEquals(ResourceUpdateStatus.FAILED, rows.getValue(result.runId!!).status)
        assertEquals("old client", read("client.lua"))
    }

    @Test
    fun `live without a test is the owner's call with a reason`() {
        server.kind = GameServerKind.LIVE
        assertFalse(service.plan(server, "te_test", admin).ok, "an admin who is no owner needs a test")
        assertFalse(service.plan(server, "te_test", owner).ok, "no reason")
        assertFalse(service.plan(server, "te_test", owner, "   ").ok, "a blank reason")
        val result = service.plan(server, "te_test", owner, "hotfix for the crash at start")
        assertTrue(result.ok, result.message.key)
        val run = rows.getValue(result.runId!!)
        assertEquals("hotfix for the crash at start", run.reason)
        assertEquals(null, run.sourceUpdateId)
    }

    @Test
    fun `restart now needs the right to control resources`() {
        val member = WebUser(user = User(username = "Member", discordIdLong = 2L), id = 6)
        member.permissions.canUpdateResourcesTest = true
        val run = planned()
        assertFalse(service.install(run.id!!, emptySet(), ResourceRestartMode.NOW, member).ok)
        assertTrue(service.install(run.id!!, emptySet(), ResourceRestartMode.NEXT_RESTART, member).ok)
    }

    @Test
    fun `a te_bridge too old for the release gets no button`() {
        server.resources = RunningResources.write(listOf(
            RunningResource("te_test", "1.0.0", folder = "[te]/te_test"), RunningResource("te_bridge", "1.0.0"),
        ))
        val row = service.rows(server).single { it.resource == "te_test" }
        assertEquals(UpdateRowState.BRIDGE_TOO_OLD, row.state)
        assertFalse(service.plan(server, "te_test", admin).ok)
    }

    @Test
    fun `the folder is found without a report of te_bridge`() {
        server.resources = RunningResources.write(listOf(RunningResource("te_test", "1.0.0")))
        assertEquals("[te]/te_test", planned().folder)
    }

    @Test
    fun `a second copy of the resource stops the plan`() {
        Files.createDirectories(resources.resolve("[other]/te_test"))
        Files.writeString(resources.resolve("[other]/te_test/fxmanifest.lua"), "version '1.0.0'\n")
        server.resources = RunningResources.write(listOf(RunningResource("te_test", "1.0.0")))
        assertEquals(ResourceUpdateStatus.FAILED, planned().status)
    }

    @Test
    fun `a manifest version is read from the usual forms`() {
        assertEquals("1.2.3", ResourceFolders.manifestVersion("fx_version 'cerulean'\nversion '1.2.3'\n"))
        assertEquals("1.2.3", ResourceFolders.manifestVersion("version \"1.2.3\""))
        assertEquals(null, ResourceFolders.manifestVersion("-- version '1.0.0'\n"))
    }

    private fun planned(): ResourceUpdateRun {
        val result = service.plan(server, "te_test", admin)
        assertTrue(result.ok, result.message.key)
        return rows.getValue(result.runId!!)
    }

    /** An update of te_test to the release that became active on the second (test) server. */
    private fun tested(sha256: String) {
        rows[TESTED_ID] = ResourceUpdateRun(
            serverId = testServer.id, serverName = testServer.name, resource = "te_test", folder = "[te]/te_test",
            fromVersion = "1.0.0", toVersion = "1.1.0", repo = OfficialRepo.SCRIPTS.slug, releaseTag = "te_test-v1.1.0",
            status = ResourceUpdateStatus.ACTIVE, zipSha256 = sha256, id = TESTED_ID,
        )
    }

    private fun report(version: String) {
        server.resources = RunningResources.write(listOf(RunningResource("te_test", version, folder = "[te]/te_test")))
    }

    private fun write(path: String, text: String) {
        Files.createDirectories(file(path).parent)
        Files.writeString(file(path), text)
    }

    private fun read(path: String): String = Files.readString(file(path))

    private fun zip(name: String, entries: Map<String, String>): Path {
        val path = temp.resolve(name)
        ZipOutputStream(Files.newOutputStream(path)).use { out ->
            entries.forEach { (file, text) ->
                out.putNextEntry(ZipEntry("te_test/$file"))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
        return path
    }

    private fun repository(): ResourceUpdateRunRepository {
        val repository = mock(ResourceUpdateRunRepository::class.java)
        `when`(repository.save(any(ResourceUpdateRun::class.java))).thenAnswer { invocation ->
            invocation.getArgument<ResourceUpdateRun>(0).also { run ->
                if (run.id == null) run.id = (rows.keys.maxOrNull() ?: 0) + 1
                rows[run.id!!] = run
            }
        }
        `when`(repository.findById(anyLong())).thenAnswer { Optional.ofNullable(rows[it.getArgument<Long>(0)]) }
        `when`(repository.findAllByStatusIn(anyCollection())).thenAnswer { invocation ->
            val statuses = invocation.getArgument<Collection<ResourceUpdateStatus>>(0)
            rows.values.filter { it.status in statuses }
        }
        `when`(repository.findFirstByServerIdAndResourceOrderByCreatedAtDescIdDesc(anyLong(), anyString())).thenAnswer { invocation ->
            rows.values.filter { it.serverId == invocation.getArgument<Long>(0) && it.resource == invocation.getArgument<String>(1) }.maxByOrNull { it.id!! }
        }
        `when`(repository.findAllByResourceAndToVersionAndStatus(anyString(), anyString(), eq(ResourceUpdateStatus.ACTIVE) ?: ResourceUpdateStatus.ACTIVE)).thenAnswer { invocation ->
            rows.values.filter {
                it.resource == invocation.getArgument<String>(0) && it.toVersion == invocation.getArgument<String>(1) &&
                    it.status == invocation.getArgument<ResourceUpdateStatus>(2)
            }
        }
        return repository
    }

    /** The scripts repository knows te_test 1.1.0, needing te_bridge 1.1.0; the panel repository has no release. */
    private class FakeIndex : ReleaseHttp {
        override fun get(url: String, maxBytes: Long, headers: Map<String, String>): HttpAnswer =
            if (url.contains("te-scripts")) {
                val json = """{"schema":1,"repo":"TopicElite/te-scripts","resources":{"te_test":{"version":"1.1.0","tag":"te_test-v1.1.0","bridgeMin":"1.1.0"}}}"""
                HttpAnswer(200, json.toByteArray(), emptyMap())
            } else HttpAnswer(404, ByteArray(0), emptyMap())

        override fun download(url: String, maxBytes: Long, out: OutputStream): Int = 404
    }

    private inner class FakeArtifacts : ReleaseArtifacts {
        override fun fetch(repo: OfficialRepo, tag: String, file: String): VerifiedArtifact {
            val path = archives["$tag/$file"] ?: throw UpdateException("missing $tag/$file", UiMessage("updates.error.asset-missing", file, tag))
            return VerifiedArtifact(path, ArtifactDownloader.sha256(path), repo, tag)
        }

        override fun cached(repo: OfficialRepo, tag: String, file: String, sha256: String): VerifiedArtifact? =
            archives["$tag/$file"]?.let { VerifiedArtifact(it, ArtifactDownloader.sha256(it), repo, tag) }?.takeIf { it.sha256 == sha256 }

        override fun maxBytes(): Long = 10L * 1024 * 1024
    }

    private inner class FakeRestarts : ResourceRestarts {
        override fun available(server: GameServer): Boolean = restartsAvailable

        override fun restart(server: GameServer, resource: String, by: User?): UiMessage? {
            restartProblem?.let { return it }
            restarted += resource
            return null
        }
    }

    private companion object {
        const val OWNER_ID = 900_000_000_000_000_007L
        const val TESTED_ID = 1000L
    }
}
