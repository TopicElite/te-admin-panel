package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.settings.TestSettings
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.gameserver.MemoryServerFileLocks
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore
import de.topicelite.admin_panel.gameserver.ssh.ProcessResult
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.transfer.Rsync
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategies
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.settings.SecretCipher
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Transfer, restore and rollback between two local folders. The SSH ways share the same code below
 * `TransferStrategy` and are covered in `TransferStrategiesTest`. Needs rsync on the test host;
 * [DeployTransferServiceWithoutRsyncTest] runs the same cases on the way without rsync.
 */
open class DeployTransferServiceTest {

    /** `false`: the panel host has no rsync, every copy goes through `FileAccessTransfer`. */
    protected open val withRsync = true

    @TempDir lateinit var temp: Path
    private lateinit var service: DeployTransferService
    private lateinit var files: GameServerFiles
    private lateinit var source: GameServer
    private lateinit var target: GameServer
    private val log = mutableListOf<String>()
    private val locks = MemoryServerFileLocks()

    @BeforeEach
    fun setUp() {
        if (withRsync) assumeTrue(runCatching { ProcessBuilder("rsync", "--version").start().waitFor() == 0 }.getOrDefault(false), "rsync missing")
        source = server("test", GameServerKind.TEST, Files.createDirectories(temp.resolve("test/resources")), 1)
        target = server("live", GameServerKind.LIVE, Files.createDirectories(temp.resolve("live/resources")), 2)
        val cipher = SecretCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 1 }))
        val ssh = SshClient(KnownHostsStore(temp.resolve("data").toString()), ProcessRunner())
        files = GameServerFiles(GameServerConnections(cipher), ssh)
        val config = DeployConfig(PanelDataDir(temp.resolve("panel-data").toString()), TestSettings.service())
        val processes = if (withRsync) ProcessRunner() else NoRsync()
        service = DeployTransferService(config, files, TransferStrategies(Rsync(ssh, processes), temp.resolve("data").toString()), locks)
        write(source, "[esx]/res/config.lua", "new")
        write(source, "[esx]/res/stream/car.ytd", "car")
    }

    private fun server(key: String, kind: GameServerKind, resources: Path, id: Long) = GameServer(
        key = key, name = key.uppercase(), kind = kind, fileAccess = FileAccessType.LOCAL,
        resourcesPath = resources.toString().replace('\\', '/'), id = id,
    )

    private fun path(server: GameServer, relative: String): Path = Path.of(server.resourcesPath!!, relative)

    /** Target files get an older time: rsync skips a file whose size and time match (quick check). */
    private fun write(server: GameServer, relative: String, text: String) {
        Files.createDirectories(path(server, relative).parent)
        Files.writeString(path(server, relative), text)
        if (server == target) Files.setLastModifiedTime(path(server, relative), FileTime.from(Instant.now().minusSeconds(3600)))
    }

    private fun read(server: GameServer, relative: String): String = Files.readString(path(server, relative))

    private fun request(mode: DeployTransferMode = DeployTransferMode.COPY, paths: String = "[esx]/res") = DeployRequest(
        filePaths = paths, transferMode = mode, sourceServer = source, sourceServerName = source.name,
        targetServer = target, targetServerName = target.name, id = 7,
    )

    private fun transfer(request: DeployRequest) = service.transferAll(request, { log += it }).also {
        request.lastBackupDir = it.backupDir
        request.lastBackupLocation = it.targetLocation
    }

    @Test
    fun `a file with the same size and time but another content is copied`() {
        val file = "[esx]/res/fxmanifest.lua"
        write(source, file, "version '1.1.0'")
        write(target, file, "version '1.0.0'")
        val time = FileTime.from(Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.SECONDS))
        listOf(source, target).forEach { Files.setLastModifiedTime(path(it, file), time) }

        assertEquals(TransferOutcome.SUCCESS, transfer(request()).outcome)
        assertEquals("version '1.1.0'", read(target, file))
    }

    @Test
    fun `copy brings the path over and keeps a backup of the old state`() {
        write(target, "[esx]/res/config.lua", "old")
        write(target, "[esx]/res/only-live.lua", "keep")
        val result = transfer(request())
        assertEquals(TransferOutcome.SUCCESS, result.outcome, log.joinToString("\n"))
        assertEquals("new", read(target, "[esx]/res/config.lua"))
        assertEquals("keep", read(target, "[esx]/res/only-live.lua"))
        assertEquals("car", read(target, "[esx]/res/stream/car.ytd"))
        assertEquals("old", Files.readString(Path.of(result.backupDir, "[esx]/res/config.lua")))
        assertEquals(files.location(target, ServerRoot.RESOURCES), result.targetLocation)
        assertContains(log, "TRANSFER_DONE")
    }

    @Test
    fun `the log reports a backup only for what the target had`() {
        write(target, "[esx]/res/config.lua", "old")
        assertEquals(TransferOutcome.SUCCESS, transfer(request()).outcome, log.joinToString("\n"))
        assertContains(log, "[Backup] " + StoredText.of("js.deploy.log.backup-saved", "[esx]/res"))
    }

    @Test
    fun `a path new on the target is not reported as saved`() {
        val result = transfer(request())
        assertEquals(TransferOutcome.SUCCESS, result.outcome, log.joinToString("\n"))
        assertFalse(log.any { it.startsWith("[Backup] ⟦js.deploy.log.backup-saved") }, log.joinToString("\n"))
        assertContains(log, "[Backup] " + StoredText.of("js.deploy.log.backup-nothing", "[esx]/res"))
        assertFalse(Files.exists(Path.of(result.backupDir, "[esx]/res")))
    }

    @Test
    fun `delete and reupload removes what only the target had`() {
        write(target, "[esx]/res/only-live.lua", "gone")
        assertEquals(TransferOutcome.SUCCESS, transfer(request(DeployTransferMode.DELETE_AND_REUPLOAD)).outcome)
        assertFalse(Files.exists(path(target, "[esx]/res/only-live.lua")))
        assertEquals("new", read(target, "[esx]/res/config.lua"))
    }

    @Test
    fun `delete only needs no source and skips what is missing`() {
        write(target, "[esx]/old", "x")
        val request = request(DeployTransferMode.DELETE_ONLY, "[esx]/old\n[esx]/never").apply { sourceServer = null }
        assertEquals(TransferOutcome.SUCCESS, transfer(request).outcome)
        assertFalse(Files.exists(path(target, "[esx]/old")))
        assertContains(log, "[Delete] " + StoredText.of("js.deploy.log.delete-skipped", "[esx]/never"))
    }

    @Test
    fun `a path missing on the source stops before the target is touched`() {
        write(target, "[esx]/res/config.lua", "old")
        val result = transfer(request(paths = "[esx]/res\n[esx]/gone"))
        assertEquals(TransferOutcome.FAILED, result.outcome)
        assertTrue(log.any { it.contains("[esx]/gone") })
        assertEquals("old", read(target, "[esx]/res/config.lua"))
    }

    @Test
    fun `the same folder as source and target is refused`() {
        val request = request().apply { targetServer = server("copy", GameServerKind.LIVE, Path.of(source.resourcesPath!!), 3) }
        assertEquals(TransferOutcome.FAILED, transfer(request).outcome)
        assertTrue(log.any { it.contains("⟦js.deploy.log.overlap|") }, log.joinToString("\n"))
    }

    @Test
    fun `the same folder is named before a path that is missing there`() {
        val request = request(paths = "[esx]/gone").apply { targetServer = server("copy", GameServerKind.LIVE, Path.of(source.resourcesPath!!), 3) }
        assertEquals(TransferOutcome.FAILED, transfer(request).outcome)
        assertTrue(log.any { it.contains("⟦js.deploy.log.overlap|") }, log.joinToString("\n"))
        assertFalse(log.any { it.contains("missing-on-source") }, log.joinToString("\n"))
    }

    @Test
    fun `the backup folder is named in the system time zone`() {
        val before = SystemTime.nowLocal().withNano(0)
        val result = transfer(request())
        val name = Path.of(result.backupDir).fileName.toString()
        val stamp = java.time.LocalDateTime.parse(name, java.time.format.DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"))
        assertTrue(!stamp.isBefore(before) && !stamp.isAfter(SystemTime.nowLocal()), "$name vs $before")
    }

    @Test
    fun `a failure halfway puts back what had a backup`() {
        assumeTrue(Files.getFileStore(temp).supportsFileAttributeView("posix") && System.getProperty("user.name") != "root")
        write(target, "[esx]/res/config.lua", "old")
        write(source, "[esx]/broken/secret.lua", "x")
        write(target, "[esx]/broken/secret.lua", "live")
        Files.setPosixFilePermissions(path(source, "[esx]/broken/secret.lua"), PosixFilePermissions.fromString("---------"))
        val result = transfer(request(DeployTransferMode.DELETE_AND_REUPLOAD, "[esx]/res\n[esx]/broken"))
        assertEquals(TransferOutcome.FAILED, result.outcome, log.joinToString("\n"))
        assertEquals("old", read(target, "[esx]/res/config.lua"))
        assertEquals("live", read(target, "[esx]/broken/secret.lua"))
    }

    @Test
    fun `rollback restores the old state and removes what was new`() {
        write(target, "[esx]/res/config.lua", "old")
        val request = request(paths = "[esx]/res\n[standalone]/new")
        write(source, "[standalone]/new/a.lua", "a")
        assertEquals(TransferOutcome.SUCCESS, transfer(request).outcome)
        val result = service.rollback(request) { log += it }
        assertEquals(TransferOutcome.SUCCESS, result.outcome)
        assertEquals("old", read(target, "[esx]/res/config.lua"))
        assertFalse(Files.exists(path(target, "[esx]/res/stream")))
        assertFalse(Files.exists(path(target, "[standalone]/new")))
        assertTrue(service.backupStatus(request).available)
        // The log for the request names every path
        assertContains(result.log, StoredText.of("js.deploy.log.restored", "[esx]/res"))
        assertContains(result.log, StoredText.of("js.deploy.log.rollback-removed", "[standalone]/new"))
    }

    @Test
    fun `rollback removes the folders the transfer created and keeps the ones the target had`() {
        Files.createDirectories(path(target, "[keep]"))
        write(source, "[new]/deep/res/a.lua", "a")
        write(source, "[keep]/res/b.lua", "b")
        val request = request(paths = "[new]/deep/res\n[keep]/res")
        assertEquals(TransferOutcome.SUCCESS, transfer(request).outcome, log.joinToString("\n"))
        assertEquals(TransferOutcome.SUCCESS, service.rollback(request) { log += it }.outcome, log.joinToString("\n"))
        assertFalse(Files.exists(path(target, "[new]")), log.joinToString("\n"))
        assertTrue(Files.isDirectory(path(target, "[keep]")), log.joinToString("\n"))
        assertFalse(Files.exists(path(target, "[keep]/res")))
        assertContains(log, "[Rollback] " + StoredText.of("js.deploy.log.rollback-folder-removed", "[new]"))
    }

    @Test
    fun `rollback leaves a created folder that holds other files by now`() {
        write(source, "[new]/res/a.lua", "a")
        val request = request(paths = "[new]/res")
        assertEquals(TransferOutcome.SUCCESS, transfer(request).outcome)
        write(target, "[new]/other/x.lua", "x")
        assertEquals(TransferOutcome.SUCCESS, service.rollback(request) { log += it }.outcome)
        assertFalse(Files.exists(path(target, "[new]/res")))
        assertEquals("x", read(target, "[new]/other/x.lua"))
    }

    @Test
    fun `a transfer waits for nobody and touches nothing while the target is locked`() {
        write(target, "[esx]/res/config.lua", "old")
        locks.occupy(target, "resource update te_bridge")
        val result = transfer(request())
        assertEquals(TransferOutcome.FAILED, result.outcome)
        assertEquals("old", read(target, "[esx]/res/config.lua"))
        assertTrue(log.any { it.contains("⟦js.deploy.log.locked|") }, log.joinToString("\n"))
    }

    @Test
    fun `rollback is refused when the target points to another folder now`() {
        val request = request()
        assertEquals(TransferOutcome.SUCCESS, transfer(request).outcome)
        target.resourcesPath = Files.createDirectories(temp.resolve("elsewhere/resources")).toString().replace('\\', '/')
        Files.writeString(Files.createDirectories(path(target, "[esx]/res")).resolve("x.lua"), "keep")
        val result = service.rollback(request) { log += it }
        assertEquals(TransferOutcome.FAILED, result.outcome)
        assertContains(result.log, "⟦js.deploy.log.location-changed|")
        assertEquals("keep", read(target, "[esx]/res/x.lua"))
        assertTrue(log.any { it.contains("⟦js.deploy.log.location-changed|") }, log.joinToString("\n"))
    }
}

/** As if rsync were missing on the panel host (Windows): `rsync --version` cannot be started. */
private class NoRsync : ProcessRunner() {
    override fun run(command: List<String>, stdin: ByteArray, timeout: java.time.Duration): ProcessResult =
        throw java.io.IOException("Cannot run program \"${command.first()}\"")
}

/** Transfer, backup, restore and rollback on the way without rsync. */
class DeployTransferServiceWithoutRsyncTest : DeployTransferServiceTest() {
    override val withRsync = false
}
