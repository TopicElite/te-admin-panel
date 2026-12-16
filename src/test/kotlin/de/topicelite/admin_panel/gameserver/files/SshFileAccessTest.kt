package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.gameserver.TestSshdImage
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.HostKeyMismatchException
import de.topicelite.admin_panel.gameserver.ssh.HostKeyNotConfirmedException
import de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.ssh.SshConnectionException
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import org.junit.jupiter.api.AfterAll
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [SshFileAccess] against a real sshd with real host keys. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
class SshFileAccessTest {

    private class Sshd : GenericContainer<Sshd>(TestSshdImage.create())

    private lateinit var files: FileAccess
    private lateinit var strict: FileAccess

    @BeforeEach
    fun resetServer() {
        remote("rm -rf /home/panel/server /home/panel/outside && mkdir -p /home/panel/server/resources /home/panel/outside")
        remote("echo -n secret > /home/panel/outside/secret.txt && ln -s /home/panel/outside /home/panel/server/resources/escape")
        remote("ln -s /home/panel/missing /home/panel/server/resources/dangling && chown -R panel:panel /home/panel/server /home/panel/outside")
        files = SshFileAccess(client(), target(), ROOT)
        strict = SshFileAccess(client(), target(), ROOT, SymlinkPolicy.FORBIDDEN)
    }

    private fun text(path: String) = files.read(path).toString(Charsets.UTF_8)

    @Test
    fun `writes reads lists and deletes`() {
        files.write("[bl]/my res/config.lua", "a = 1".toByteArray())
        assertEquals("a = 1", text("[bl]/my res/config.lua"))
        assertEquals(listOf("my res" to FileType.DIRECTORY), files.list("[bl]").map { it.name to it.type })
        files.write("[bl]/my res/config.lua", "x".toByteArray())
        assertEquals("x", text("[bl]/my res/config.lua"))
        val info = files.list("[bl]/my res").single()
        assertEquals("config.lua" to 1L, info.name to info.size)
        assertTrue(info.modifiedEpochSec > 0)
        files.delete("[bl]")
        assertFalse(files.exists("[bl]"))
    }

    @Test
    fun `binary content with NUL bytes arrives unchanged`() {
        val content = ByteArray(70_000) { (it % 256).toByte() }
        files.write("stream/model.ytd", content)
        assertTrue(content.contentEquals(files.read("stream/model.ytd")))
    }

    @Test
    fun `write modes and sizes`() {
        assertFailsWith<FileMissingException> { files.write("a.cfg", ByteArray(1), WriteMode.REPLACE) }
        files.write("a.cfg", "1".toByteArray(), WriteMode.CREATE)
        assertFailsWith<FileExistsException> { files.write("a.cfg", "2".toByteArray(), WriteMode.CREATE) }
        assertEquals("1", text("a.cfg"))
        assertFailsWith<FileMissingException> { files.read("gone") }
        assertFailsWith<FileMissingException> { files.list("gone") }
        assertFailsWith<FileAccessException> { files.read("a.cfg", maxBytes = 0) }
    }

    @Test
    fun `names are never interpreted by the remote shell`() {
        listOf("\$(touch pwned)", "`touch pwned`", "a; touch pwned", "it's \"quoted\"", "-rf", "*").forEach { name ->
            files.write("names/$name", name.toByteArray())
            assertEquals(name, text("names/$name"))
        }
        assertEquals(6, files.list("names").size)
        files.delete("names/*")
        assertEquals(5, files.list("names").size)
        assertEquals("", remote("find / -name pwned -not -path '/proc/*' 2>/dev/null").trim())
    }

    @Test
    fun `symlinks out of the root are refused`() {
        assertFailsWith<UnsafePathException> { files.read("escape/secret.txt") }
        assertFailsWith<UnsafePathException> { files.list("escape") }
        assertFailsWith<UnsafePathException> { files.write("escape/new.txt", ByteArray(1)) }
        assertFailsWith<UnsafePathException> { files.delete("escape/secret.txt") }
        assertFailsWith<UnsafePathException> { files.write("dangling", ByteArray(1)) }
        assertEquals("secret.txt", remote("ls /home/panel/outside").trim())
        files.delete("escape")
        assertEquals("secret", remote("cat /home/panel/outside/secret.txt").trim())
    }

    @Test
    fun `check needs one connection for all paths`() {
        files.write("here/file.txt", "x".toByteArray())
        val check = files.check(listOf("here", "here/file.txt", "gone/deep", "escape", "escape/secret.txt", "dangling"))
        assertEquals(listOf("gone/deep"), check.missing)
        assertEquals(listOf("escape", "escape/secret.txt", "dangling"), check.outside)
    }

    @Test
    fun `forbidden symlinks inside the root`() {
        files.write("real/file.txt", "inside".toByteArray())
        remote("ln -s $ROOT/real $ROOT/alias")
        assertEquals("inside", text("alias/file.txt"))
        assertEquals("$ROOT/real/file.txt", files.realPath("alias/file.txt"))
        assertFailsWith<UnsafePathException> { strict.read("alias/file.txt") }
        assertEquals("inside", strict.read("real/file.txt").toString(Charsets.UTF_8))
    }

    @Test
    fun `new files take their mode from a reference or their folder, existing ones keep it`() {
        remote("chmod 750 $ROOT && touch $ROOT/server.cfg && chmod 640 $ROOT/server.cfg && chown panel:panel $ROOT/server.cfg")
        files.write("configs/a.cfg", "x".toByteArray(), WriteMode.CREATE, permissionsLike = "server.cfg")
        assertEquals("640", mode("configs/a.cfg"))
        assertEquals("750", mode("configs"))
        files.write("plain.lua", "x".toByteArray())
        assertEquals("640", mode("plain.lua"))
        remote("chmod 600 $ROOT/plain.lua")
        files.write("plain.lua", "changed".toByteArray())
        assertEquals("600", mode("plain.lua"))
    }

    @Test
    fun `folders, presence and permissions`() {
        files.createFolders("[bl]/new/deep")
        assertEquals("d", remote("stat -c %F $ROOT/[bl]/new/deep | cut -c1").trim())
        assertTrue(files.isPresent("dangling"))
        assertFalse(files.isPresent("[bl]/gone"))
        files.write("[bl]/new/run.sh", "x".toByteArray())
        remote("chmod 700 $ROOT/[bl]/new/run.sh $ROOT/[bl]/new && chmod 600 /home/panel/outside/secret.txt")
        files.adoptPermissions("[bl]")
        assertEquals("644", mode("[bl]/new/run.sh"))
        assertEquals("755", mode("[bl]/new"))
        assertFailsWith<UnsafePathException> { files.adoptPermissions("escape/secret.txt") }
        assertEquals("600", remote("stat -c %a /home/panel/outside/secret.txt").trim())
    }

    @Test
    fun `another host key than the confirmed one aborts the connection`() {
        val foreign = HostKey.parseStored(Files.readString(temp.resolve("client.pub")).trim())
        val access = SshFileAccess(client(), target(hostKeys = foreign, alias = "changed"), ROOT)
        assertFailsWith<HostKeyMismatchException> { access.list() }
        assertFailsWith<HostKeyMismatchException> { access.write("x", ByteArray(1)) }
    }

    @Test
    fun `without confirmed host keys there is no connection at all`() {
        assertFailsWith<HostKeyNotConfirmedException> { SshFileAccess(client(), target(hostKeys = emptyList()), ROOT).list() }
    }

    @Test
    fun `scanned host keys carry the fingerprints the server shows`() {
        val keys = client().scanHostKeys(sshdHost(), sshd.getMappedPort(22))
        assertTrue(keys.any { it.type == "ssh-ed25519" })
        val onServer = remote("ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub")
        assertTrue(onServer.contains(keys.first { it.type == "ssh-ed25519" }.fingerprint), onServer)
        // The command the server page offers, independent of where the key files lie
        val scannedOnServer = remote("ssh-keyscan -p 22 127.0.0.1 2>/dev/null | ssh-keygen -lf -")
        keys.forEach { assertTrue(scannedOnServer.contains(it.fingerprint), scannedOnServer) }
    }

    @Test
    fun `an unreachable server is a connection problem`() {
        val nobody = target().copy(user = "nobody-here")
        assertFailsWith<SshConnectionException> { SshFileAccess(client(), nobody, ROOT).list() }
    }

    private fun mode(path: String) = remote("stat -c %a $ROOT/$path").trim()

    companion object {
        private const val ROOT = "/home/panel/server/resources"

        @TempDir @JvmStatic
        lateinit var temp: Path
        private lateinit var sshd: Sshd
        private lateinit var serverKeys: List<HostKey>

        @BeforeAll @JvmStatic
        fun start() {
            val keygen = ProcessBuilder("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", temp.resolve("client").toString()).start()
            check(keygen.waitFor(20, TimeUnit.SECONDS) && keygen.exitValue() == 0) { "ssh-keygen failed" }
            Files.setPosixFilePermissions(temp.resolve("client"), PosixFilePermissions.fromString("rw-------"))
            sshd = Sshd().withExposedPorts(22).waitingFor(Wait.forLogMessage(".*Server listening.*", 1))
            sshd.start()
            remote("mkdir -p /home/panel/.ssh")
            sshd.copyFileToContainer(Transferable.of(Files.readString(temp.resolve("client.pub"))), "/home/panel/.ssh/authorized_keys")
            // The copy keeps the uid of the user running the tests (rootless Docker: 1011 on the live-server runner);
            // sshd refuses an authorized_keys owned by anyone but root or panel.
            remote("chown -R panel:panel /home/panel/.ssh && chmod 700 /home/panel/.ssh && chmod 600 /home/panel/.ssh/authorized_keys")
            serverKeys = client().scanHostKeys(sshdHost(), sshd.getMappedPort(22))
        }

        @AfterAll @JvmStatic
        fun stop() = sshd.stop()

        /**
         * Docker may publish the IPv4 and the IPv6 side of a port on different host ports, while
         * `getMappedPort` names the IPv4 one. Where "localhost" resolves to ::1 first (the CI runner
         * since its /etc/hosts was rewritten on 08.12.2026), ssh-keyscan then reaches nothing.
         */
        private fun sshdHost(): String = if (sshd.host == "localhost") "127.0.0.1" else sshd.host

        private fun client() = SshClient(KnownHostsStore(temp.resolve("panel data").toString()), ProcessRunner())

        private fun target(hostKeys: List<HostKey> = serverKeys, alias: String = "test") =
            SshTarget(alias, sshdHost(), sshd.getMappedPort(22), "panel", temp.resolve("client").toString(), hostKeys)

        private fun remote(command: String): String = sshd.execInContainer("bash", "-c", command).stdout
    }
}
