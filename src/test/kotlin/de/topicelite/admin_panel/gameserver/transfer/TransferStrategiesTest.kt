package de.topicelite.admin_panel.gameserver.transfer

import de.topicelite.admin_panel.gameserver.TestSshdImage
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import de.topicelite.admin_panel.gameserver.files.SshFileAccess
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.junit.jupiter.Testcontainers
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The three ways of [TransferStrategies]: both folders local, one over SSH, both over SSH through the
 * panel. Needs rsync on the test host and Docker for the sshd; skipped without either.
 */
@Testcontainers(disabledWithoutDocker = true)
class TransferStrategiesTest {

    private class Sshd : GenericContainer<Sshd>(TestSshdImage.create())

    @TempDir lateinit var local: Path
    private lateinit var localSource: FileAccess
    private lateinit var localTarget: FileAccess
    private lateinit var remoteSource: FileAccess
    private lateinit var remoteTarget: FileAccess
    private lateinit var strategies: TransferStrategies

    @BeforeEach
    fun setUp() {
        remote("rm -rf /home/panel/a /home/panel/b && mkdir -p /home/panel/a /home/panel/b && chown -R panel:panel /home/panel/a /home/panel/b")
        localSource = LocalFileAccess(Files.createDirectory(local.resolve("source")).toString())
        localTarget = LocalFileAccess(Files.createDirectory(local.resolve("target")).toString())
        remoteSource = SshFileAccess(client(), target(), "/home/panel/a")
        remoteTarget = SshFileAccess(client(), target(), "/home/panel/b")
        strategies = TransferStrategies(Rsync(client(), ProcessRunner()), local.resolve("panel data").toString())
        sample(localSource)
        sample(remoteSource)
    }

    /** `[esx]` next to `e`: an unescaped remote path would take the wrong folder. */
    private fun sample(files: FileAccess) {
        files.write("[esx]/my res/config.lua", "right".toByteArray())
        files.write("[esx]/my res/stream/car.ytd", ByteArray(50_000) { it.toByte() })
        files.write("e/my res/config.lua", "wrong".toByteArray())
    }

    private fun text(files: FileAccess, path: String) = files.read(path).toString(Charsets.UTF_8)

    private fun assertCopied(target: FileAccess) {
        assertEquals("right", text(target, "[esx]/my res/config.lua"))
        assertEquals(50_000, target.read("[esx]/my res/stream/car.ytd").size)
        assertTrue(!target.exists("e"), "the wildcard must not have picked another folder")
    }

    @Test
    fun `local to local`() {
        strategies.between(localSource, localTarget).copyTree("[esx]/my res")
        assertCopied(localTarget)
    }

    @Test
    fun `local to SSH and SSH to local`() {
        strategies.between(localSource, remoteTarget).copyTree("[esx]/my res")
        assertCopied(remoteTarget)
        strategies.between(remoteSource, localTarget).copyTree("[esx]/my res/config.lua")
        assertEquals("right", text(localTarget, "[esx]/my res/config.lua"))
    }

    @Test
    fun `SSH to SSH passes through the panel and leaves no staging behind`() {
        val percents = mutableListOf<Int>()
        val progress = object : TransferProgress {
            override fun percent(percent: Int, speed: String) {
                percents += percent
            }
        }
        strategies.between(remoteSource, remoteTarget).copyTree("[esx]/my res", progress)
        assertCopied(remoteTarget)
        assertTrue(percents.all { it in 0..100 } && percents.isNotEmpty())
        assertEquals(emptyList(), Files.list(local.resolve("panel data/transfer")).use { it.toList() })
    }

    @Test
    fun `updating keeps files only the target has and overwrites the others`() {
        localTarget.write("[esx]/my res/config.lua", "old".toByteArray())
        localTarget.write("[esx]/my res/only-here.lua", "keep".toByteArray())
        strategies.between(localSource, localTarget).copyTree("[esx]/my res")
        assertEquals("right", text(localTarget, "[esx]/my res/config.lua"))
        assertEquals("keep", text(localTarget, "[esx]/my res/only-here.lua"))
    }

    @Test
    fun `symlinks are copied as symlinks`() {
        Files.createSymbolicLink(local.resolve("source/[esx]/my res/link"), local.resolve("target"))
        strategies.between(localSource, remoteTarget).copyTree("[esx]/my res")
        assertEquals("link", remote("test -L '/home/panel/b/[esx]/my res/link' && echo link").trim())
    }

    @Test
    fun `the same or nested folders are refused`() {
        val nested = LocalFileAccess(local.resolve("source/[esx]").toString())
        assertFailsWith<TransferFailedException> { strategies.between(localSource, localSource) }
        assertFailsWith<TransferFailedException> { strategies.between(localSource, nested) }
        assertFailsWith<TransferFailedException> { strategies.between(remoteSource, SshFileAccess(client(), target(alias = "other"), "/home/panel/a")) }
    }

    @Test
    fun `a missing source fails without touching the target`() {
        localTarget.write("[esx]/gone/keep.lua", "keep".toByteArray())
        assertFailsWith<TransferFailedException> { strategies.between(localSource, localTarget).copyTree("[esx]/gone") }
        assertEquals("keep", text(localTarget, "[esx]/gone/keep.lua"))
    }

    companion object {
        @TempDir @JvmStatic
        lateinit var keys: Path
        private lateinit var sshd: Sshd
        private lateinit var serverKeys: List<HostKey>

        @BeforeAll @JvmStatic
        fun start() {
            assumeTrue(runCatching { ProcessBuilder("rsync", "--version").start().waitFor() == 0 }.getOrDefault(false), "rsync missing")
            val keygen = ProcessBuilder("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", keys.resolve("client").toString()).start()
            check(keygen.waitFor(20, TimeUnit.SECONDS) && keygen.exitValue() == 0) { "ssh-keygen failed" }
            Files.setPosixFilePermissions(keys.resolve("client"), PosixFilePermissions.fromString("rw-------"))
            sshd = Sshd().withExposedPorts(22).waitingFor(Wait.forLogMessage(".*Server listening.*", 1))
            sshd.start()
            remote("mkdir -p /home/panel/.ssh")
            sshd.copyFileToContainer(Transferable.of(Files.readString(keys.resolve("client.pub"))), "/home/panel/.ssh/authorized_keys")
            // The copy keeps the uid of the user running the tests (rootless Docker: 1011 on the live-server runner);
            // sshd refuses an authorized_keys owned by anyone but root or panel.
            remote("chown -R panel:panel /home/panel/.ssh && chmod 700 /home/panel/.ssh && chmod 600 /home/panel/.ssh/authorized_keys")
            serverKeys = client().scanHostKeys(sshdHost(), sshd.getMappedPort(22))
        }

        @AfterAll @JvmStatic
        fun stop() {
            if (::sshd.isInitialized) sshd.stop()
        }

        /**
         * Docker may publish the IPv4 and the IPv6 side of a port on different host ports, while
         * `getMappedPort` names the IPv4 one. Where "localhost" resolves to ::1 first (the CI runner
         * since its /etc/hosts was rewritten on 08.12.2026), ssh-keyscan then reaches nothing.
         */
        private fun sshdHost(): String = if (sshd.host == "localhost") "127.0.0.1" else sshd.host

        private fun client() = SshClient(KnownHostsStore(keys.resolve("known").toString()), ProcessRunner())

        private fun target(alias: String = "test") =
            SshTarget(alias, sshdHost(), sshd.getMappedPort(22), "panel", keys.resolve("client").toString(), serverKeys)

        private fun remote(command: String): String = sshd.execInContainer("bash", "-c", command).stdout
    }
}
