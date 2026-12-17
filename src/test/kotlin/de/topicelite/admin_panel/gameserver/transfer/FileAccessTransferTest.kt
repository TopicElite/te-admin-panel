package de.topicelite.admin_panel.gameserver.transfer

import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.FileExistsException
import de.topicelite.admin_panel.gameserver.files.FileHost
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import de.topicelite.admin_panel.gameserver.files.SymlinkPolicy
import de.topicelite.admin_panel.gameserver.files.UnsafePathException
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.ProcessResult
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The way without rsync, between two local folders: needs neither rsync nor Docker. */
class FileAccessTransferTest {

    @TempDir lateinit var temp: Path
    private lateinit var sourceDir: Path
    private lateinit var targetDir: Path
    private lateinit var source: FileAccess
    private lateinit var target: FileAccess

    @BeforeEach
    fun setUp() {
        sourceDir = Files.createDirectory(temp.resolve("source"))
        targetDir = Files.createDirectory(temp.resolve("target"))
        source = LocalFileAccess(sourceDir.toString())
        target = LocalFileAccess(targetDir.toString())
        source.write("[esx]/my res/config.lua", "right".toByteArray())
        source.write("[esx]/my res/stream/car.ytd", ByteArray(300_000) { it.toByte() })
        source.write("e/my res/config.lua", "wrong".toByteArray())
    }

    private fun text(files: FileAccess, path: String) = files.read(path).toString(Charsets.UTF_8)

    private fun symlink(link: Path, to: Path) {
        try {
            Files.createSymbolicLink(link, to)
        } catch (e: IOException) {
            assumeTrue(false, "symlinks not available: ${e.message}")
        } catch (e: UnsupportedOperationException) {
            assumeTrue(false, "symlinks not available: ${e.message}")
        }
    }

    @Test
    fun `copies a folder with everything in it`() {
        FileAccessTransfer(source, target).copyTree("[esx]/my res")
        assertEquals("right", text(target, "[esx]/my res/config.lua"))
        assertContentEquals(ByteArray(300_000) { it.toByte() }, target.read("[esx]/my res/stream/car.ytd"))
        assertFalse(target.exists("e"), "only the path asked for")
    }

    @Test
    fun `copies a single file`() {
        FileAccessTransfer(source, target).copyTree("[esx]/my res/config.lua")
        assertEquals("right", text(target, "[esx]/my res/config.lua"))
        assertFalse(target.exists("[esx]/my res/stream"))
    }

    @Test
    fun `keeps files only the target has and overwrites the others`() {
        target.write("[esx]/my res/config.lua", "old, and longer than the new one".toByteArray())
        target.write("[esx]/my res/only-here.lua", "keep".toByteArray())
        FileAccessTransfer(source, target).copyTree("[esx]/my res")
        assertEquals("right", text(target, "[esx]/my res/config.lua"))
        assertEquals("keep", text(target, "[esx]/my res/only-here.lua"))
    }

    @Test
    fun `an entry of another type on the target is replaced`() {
        target.write("[esx]/my res/stream", "a file where the source has a folder".toByteArray())
        target.write("[esx]/my res/config.lua/inner.lua", "a folder where the source has a file".toByteArray())
        FileAccessTransfer(source, target).copyTree("[esx]/my res")
        assertEquals("right", text(target, "[esx]/my res/config.lua"))
        assertEquals(300_000, target.read("[esx]/my res/stream/car.ytd").size)
    }

    @Test
    fun `symlinks are copied as symlinks, not followed`() {
        symlink(sourceDir.resolve("[esx]/my res/link"), Path.of("stream"))
        FileAccessTransfer(source, target).copyTree("[esx]/my res")
        val link = targetDir.resolve("[esx]/my res/link")
        assertTrue(Files.isSymbolicLink(link))
        assertEquals("stream", Files.readSymbolicLink(link).toString())
        assertEquals("stream", target.readSymlink("[esx]/my res/link"))
    }

    @Test
    fun `a symlink replaces whatever the target has there`() {
        symlink(sourceDir.resolve("[esx]/my res/link"), Path.of("config.lua"))
        target.write("[esx]/my res/link/deep.lua", "folder".toByteArray())
        FileAccessTransfer(source, target).copyTree("[esx]/my res")
        assertTrue(Files.isSymbolicLink(targetDir.resolve("[esx]/my res/link")))
    }

    @Test
    fun `a target that forbids symlinks refuses them`() {
        symlink(sourceDir.resolve("[esx]/my res/link"), Path.of("stream"))
        val strict = LocalFileAccess(targetDir.toString(), SymlinkPolicy.FORBIDDEN)
        assertFailsWith<UnsafePathException> { FileAccessTransfer(source, strict).copyTree("[esx]/my res") }
    }

    @Test
    fun `a missing source fails without touching the target`() {
        target.write("[esx]/gone/keep.lua", "keep".toByteArray())
        assertFailsWith<TransferFailedException> { FileAccessTransfer(source, target).copyTree("[esx]/gone") }
        assertFailsWith<TransferFailedException> { FileAccessTransfer(source, target).copyTree("[nothing]/gone") }
        assertEquals("keep", text(target, "[esx]/gone/keep.lua"))
    }

    @Test
    fun `the root itself is refused`() {
        assertFailsWith<TransferFailedException> { FileAccessTransfer(source, target).copyTree("") }
    }

    @Test
    fun `progress names every file and ends at 100 percent`() {
        val lines = mutableListOf<String>()
        val percents = mutableListOf<Int>()
        val speeds = mutableListOf<String>()
        FileAccessTransfer(source, target).copyTree("[esx]/my res", object : TransferProgress {
            override fun line(text: String) {
                lines += text
            }

            override fun percent(percent: Int, speed: String) {
                percents += percent
                speeds += speed
            }
        })
        assertEquals(listOf("[esx]/my res/config.lua", "[esx]/my res/stream/car.ytd"), lines)
        assertEquals(100, percents.last())
        assertEquals(percents.sorted(), percents, "never goes back")
        assertEquals(percents.distinct(), percents, "only changes are reported")
        assertTrue(speeds.all { it.endsWith("B/s") }, speeds.toString())
    }

    @Test
    fun `an unreadable source file fails as a transfer error`() {
        assumeTrue(Files.getFileStore(temp).supportsFileAttributeView("posix") && System.getProperty("user.name") != "root")
        val file = sourceDir.resolve("[esx]/my res/config.lua")
        Files.setPosixFilePermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("---------"))
        assertFailsWith<TransferFailedException> { FileAccessTransfer(source, target).copyTree("[esx]/my res") }
    }

    @Test
    fun `streams write completely and refuse what the mode forbids`() {
        target.writeFrom("a/b.bin", ByteArray(200_000) { 7 }.inputStream())
        assertContentEquals(ByteArray(200_000) { 7 }, target.openRead("a/b.bin").use { it.readBytes() })
        assertFailsWith<FileExistsException> {
            target.writeFrom("a/b.bin", "x".toByteArray().inputStream(), de.topicelite.admin_panel.gameserver.files.WriteMode.CREATE)
        }
        assertFailsWith<FileAccessException> { target.readSymlink("a/b.bin") }
        assertFailsWith<FileExistsException> { target.createSymlink("a/b.bin", "elsewhere") }
    }

    @Test
    fun `rsync is taken only when the panel host and the remote side have it`() {
        val remote = remoteLike(target, offersRsync = true)
        val noRsyncThere = remoteLike(target, offersRsync = false)
        val withRsync = TransferStrategies(Rsync(ssh(), processes(rsyncInstalled = true)), temp.resolve("data").toString())
        val withoutRsync = TransferStrategies(Rsync(ssh(), processes(rsyncInstalled = false)), temp.resolve("data").toString())

        assertIs<DirectTransfer>(withRsync.between(source, target))
        assertIs<DirectTransfer>(withRsync.between(source, remote))
        assertIs<FileAccessTransfer>(withRsync.between(source, noRsyncThere))
        assertIs<FileAccessTransfer>(withRsync.between(noRsyncThere, source))
        assertIs<FileAccessTransfer>(withoutRsync.between(source, target))
        assertIs<FileAccessTransfer>(withoutRsync.between(source, remote))
    }

    @Test
    fun `without rsync both remote sides still pass through the panel`() {
        val strategies = TransferStrategies(Rsync(ssh(), processes(rsyncInstalled = false)), temp.resolve("data").toString())
        val from = remoteLike(source, offersRsync = false, alias = "one")
        val to = remoteLike(target, offersRsync = false, alias = "two")
        val strategy = strategies.between(from, to)
        assertIs<RelayTransfer>(strategy)
        strategy.copyTree("[esx]/my res")
        assertEquals("right", text(target, "[esx]/my res/config.lua"))
        assertEquals(emptyList(), Files.list(temp.resolve("data/transfer")).use { it.toList() })
    }

    /** A local folder that claims to be on another host, as an SFTP access would. */
    private fun remoteLike(files: FileAccess, offersRsync: Boolean, alias: String = "test"): FileAccess = object : FileAccess by files {
        override val host = FileHost.Remote(SshTarget(alias, "$alias.example", 22, "panel", "/keys/id", listOf(HostKey("ssh-ed25519", alias))))
        override val remoteRsync = offersRsync
    }

    private fun ssh() = de.topicelite.admin_panel.gameserver.ssh.SshClient(
        de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore(temp.resolve("known").toString()),
        processes(rsyncInstalled = false),
    )

    private fun processes(rsyncInstalled: Boolean) = object : ProcessRunner() {
        override fun run(command: List<String>, stdin: ByteArray, timeout: Duration): ProcessResult {
            if (!rsyncInstalled) throw IOException("Cannot run program \"${command.first()}\"")
            return ProcessResult(0, ByteArray(0), "")
        }
    }
}
