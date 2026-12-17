package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.HostKeyMismatchException
import de.topicelite.admin_panel.gameserver.ssh.HostKeyNotConfirmedException
import de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SftpConnector
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.ssh.SshConnectionException
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import de.topicelite.admin_panel.gameserver.transfer.FileAccessTransfer
import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyEncryptionContext
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter
import org.apache.sshd.common.file.nativefs.NativeFileSystemFactory
import org.apache.sshd.common.keyprovider.KeyPairProvider
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.KeyPair
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [SshFileAccess] over SFTP against an SFTP server in the same JVM (Apache MINA SSHD): runs without Docker and
 * without any tool on the "server". The test against a real OpenSSH is `SshFileAccessTest` (Docker).
 */
class SftpFileAccessTest {

    private lateinit var root: Path
    private lateinit var outside: Path
    private lateinit var files: FileAccess

    @BeforeEach
    fun freshFolders() {
        val run = Files.createTempDirectory(base, "run")
        root = Files.createDirectories(run.resolve("server/resources"))
        outside = Files.createDirectories(run.resolve("outside"))
        Files.writeString(outside.resolve("secret.txt"), "secret")
        Files.createSymbolicLink(root.resolve("escape"), outside)
        files = SshFileAccess(client(), target(), root.toString())
    }

    private fun text(path: String) = files.read(path).toString(Charsets.UTF_8)

    @Test
    fun `writes reads lists and deletes`() {
        files.write("[te]/my res/config.lua", "a = 1".toByteArray())
        assertEquals("a = 1", text("[te]/my res/config.lua"))
        assertEquals(listOf("my res" to FileType.DIRECTORY), files.list("[te]").map { it.name to it.type })
        files.write("[te]/my res/config.lua", "x".toByteArray())
        assertEquals("x", text("[te]/my res/config.lua"))
        val info = files.list("[te]/my res").single()
        assertEquals("config.lua" to 1L, info.name to info.size)
        assertTrue(info.modifiedEpochSec > 0)
        assertFalse(Files.list(root.resolve("[te]/my res")).anyMatch { it.fileName.toString().endsWith(".panel-tmp") })
        files.delete("[te]")
        assertFalse(files.exists("[te]"))
    }

    @Test
    fun `binary content larger than one SFTP packet arrives unchanged`() {
        val content = ByteArray(300_000) { (it % 256).toByte() }
        files.write("stream/model.ytd", content)
        assertTrue(content.contentEquals(files.read("stream/model.ytd")))
        assertTrue(content.contentEquals(Files.readAllBytes(root.resolve("stream/model.ytd"))))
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
        Files.createDirectories(root.resolve("folder"))
        assertFailsWith<FileAccessException> { files.write("folder", ByteArray(1)) }
    }

    @Test
    fun `names travel as they are`() {
        listOf("\$(touch pwned)", "a; touch pwned", "it's \"quoted\"", "-rf", "*").forEach { name ->
            files.write("names/$name", name.toByteArray())
            assertEquals(name, text("names/$name"))
        }
        assertEquals(5, files.list("names").size)
        files.delete("names/*")
        assertEquals(4, files.list("names").size)
        assertFalse(Files.exists(root.resolve("names/pwned")))
    }

    @Test
    fun `symlinks out of the root are refused, deleting a link keeps its target`() {
        assertFailsWith<UnsafePathException> { files.read("escape/secret.txt") }
        assertFailsWith<UnsafePathException> { files.list("escape") }
        assertFailsWith<UnsafePathException> { files.write("escape/new.txt", ByteArray(1)) }
        assertFailsWith<UnsafePathException> { files.delete("escape/secret.txt") }
        assertEquals(listOf("escape"), files.check(listOf("escape")).outside)
        files.delete("escape")
        assertEquals("secret", Files.readString(outside.resolve("secret.txt")))
    }

    @Test
    fun `real path and locate report resolved SFTP paths`() {
        files.write("real/file.txt", "inside".toByteArray())
        Files.createSymbolicLink(root.resolve("alias"), root.resolve("real"))
        val rootReal = root.toRealPath().toString().replace('\\', '/')
        assertEquals("$rootReal/real/file.txt", files.realPath("alias/file.txt"))
        assertEquals("$rootReal/alias", files.locate("alias"))
        assertEquals("inside", text("alias/file.txt"))
        val strict = SshFileAccess(client(), target(), root.toString(), SymlinkPolicy.FORBIDDEN)
        assertFailsWith<UnsafePathException> { strict.read("alias/file.txt") }
    }

    @Test
    fun `new files take their mode from a reference or their folder, existing ones keep it, adopt makes plain modes`() {
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwxr-x---"))
        Files.writeString(root.resolve("server.cfg"), "")
        Files.setPosixFilePermissions(root.resolve("server.cfg"), PosixFilePermissions.fromString("rw-r-----"))
        files.write("configs/a.cfg", "x".toByteArray(), WriteMode.CREATE, permissionsLike = "server.cfg")
        assertEquals("rw-r-----", mode("configs/a.cfg"))
        assertEquals("rwxr-x---", mode("configs"))
        files.write("plain.lua", "x".toByteArray())
        assertEquals("rw-r-----", mode("plain.lua"))
        Files.setPosixFilePermissions(root.resolve("plain.lua"), PosixFilePermissions.fromString("rw-------"))
        files.write("plain.lua", "changed".toByteArray())
        assertEquals("rw-------", mode("plain.lua"))

        files.write("res/run.sh", "x".toByteArray())
        Files.setPosixFilePermissions(root.resolve("res/run.sh"), PosixFilePermissions.fromString("rwx------"))
        Files.setPosixFilePermissions(root.resolve("res"), PosixFilePermissions.fromString("rwx------"))
        files.adoptPermissions("res")
        assertEquals("rw-r--r--", mode("res/run.sh"))
        assertEquals("rwxr-xr-x", mode("res"))
    }

    @Test
    fun `the server may present any confirmed key type`() {
        listOf(ed25519, ecdsa).forEach { confirmed ->
            val access = SshFileAccess(client(), target(hostKeys = listOf(hostKeyOf(confirmed))), root.toString())
            access.write("seen.txt", "x".toByteArray())
            assertEquals("x", access.read("seen.txt").toString(Charsets.UTF_8))
        }
    }

    @Test
    fun `another host key than the confirmed one aborts the connection`() {
        val foreign = hostKeyOf(KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256))
        val access = SshFileAccess(client(), target(hostKeys = listOf(foreign)), root.toString())
        assertFailsWith<HostKeyMismatchException> { access.list() }
        assertFailsWith<HostKeyMismatchException> { access.write("x", ByteArray(1)) }
        assertFalse(Files.exists(root.resolve("x")))
    }

    @Test
    fun `without confirmed host keys there is no connection at all`() {
        assertFailsWith<HostKeyNotConfirmedException> { SshFileAccess(client(), target(hostKeys = emptyList()), root.toString()).list() }
    }

    @Test
    fun `a refused login or a closed port is a connection problem`() {
        assertFailsWith<SshConnectionException> { SshFileAccess(client(), target().copy(user = "nobody"), root.toString()).list() }
        val closed = java.net.ServerSocket(0).use { it.localPort }
        assertFailsWith<SshConnectionException> { SshFileAccess(client(), target().copy(port = closed), root.toString()).list() }
    }

    @Test
    fun `a missing root is reported, not created`() {
        val missing = SshFileAccess(client(), target(), root.resolve("gone/deeper").toString())
        assertFailsWith<FileAccessException> { missing.list() }
        assertFalse(Files.exists(root.resolve("gone")))
    }

    @Test
    fun `Windows folders become SFTP paths`() {
        assertEquals("/C:/fivem/resources", SshFileAccess.sftpPath("C:/fivem/resources"))
        assertEquals("/D:/fivem/txData", SshFileAccess.sftpPath("D:\\fivem\\txData"))
        assertEquals("/C:/fivem", SshFileAccess.sftpPath("/C:/fivem"))
        assertEquals("/srv/fivem", SshFileAccess.sftpPath("/srv/fivem"))
    }

    @Test
    fun `only host key algorithms of confirmed key types are offered`() {
        val offered = "ecdsa-sha2-nistp256,ssh-ed25519-cert-v01@openssh.com,ssh-ed25519,rsa-sha2-512,ssh-rsa"
        val ed = HostKey("ssh-ed25519", "AAAA")
        val rsa = HostKey("ssh-rsa", "AAAA")
        assertEquals("ssh-ed25519", SftpConnector.confirmedHostKeyAlgorithms(offered, listOf(ed)))
        assertEquals("rsa-sha2-512,ssh-rsa", SftpConnector.confirmedHostKeyAlgorithms(offered, listOf(rsa)))
        assertEquals("ssh-ed25519,rsa-sha2-512,ssh-rsa", SftpConnector.confirmedHostKeyAlgorithms(offered, listOf(rsa, ed)))
        assertEquals(offered, SftpConnector.confirmedHostKeyAlgorithms(offered, listOf(HostKey("ssh-dss", "AAAA"))))
    }

    @Test
    fun `relative and absolute symlinks inside the root are followed, chains out of it are caught`() {
        Files.createDirectories(root.resolve("a/b"))
        Files.writeString(root.resolve("a/b/file.txt"), "deep")
        Files.createSymbolicLink(root.resolve("up"), Path.of("a/b/../b"))
        Files.createSymbolicLink(root.resolve("a/chain"), Path.of("../escape"))
        assertEquals("deep", text("up/file.txt"))
        assertFailsWith<UnsafePathException> { files.read("a/chain/secret.txt") }
        Files.createSymbolicLink(root.resolve("loop"), Path.of("loop"))
        // A loop is never followed forever: refused as a broken link or as an error of the server
        assertFails { files.read("loop/x") }
    }

    @Test
    fun `a tree with symlinks goes to the SFTP server and back without rsync`() {
        val run = root.parent.parent
        val local = LocalFileAccess(Files.createDirectories(run.resolve("panel/source")).toString())
        local.write("[esx]/my res/config.lua", "right".toByteArray())
        local.write("[esx]/my res/stream/car.ytd", ByteArray(300_000) { it.toByte() })
        Files.createSymbolicLink(run.resolve("panel/source/[esx]/my res/link"), Path.of("stream"))
        files.write("[esx]/my res/only-here.lua", "keep".toByteArray())

        FileAccessTransfer(local, files).copyTree("[esx]/my res")
        assertEquals("right", text("[esx]/my res/config.lua"))
        assertTrue(ByteArray(300_000) { it.toByte() }.contentEquals(files.read("[esx]/my res/stream/car.ytd")))
        assertEquals("keep", text("[esx]/my res/only-here.lua"))
        assertTrue(Files.isSymbolicLink(root.resolve("[esx]/my res/link")))
        assertEquals("stream", files.readSymlink("[esx]/my res/link"))

        val back = LocalFileAccess(Files.createDirectories(run.resolve("panel/back")).toString())
        FileAccessTransfer(files, back).copyTree("[esx]/my res")
        assertEquals("stream", back.readSymlink("[esx]/my res/link"))
        assertEquals("right", back.read("[esx]/my res/config.lua").toString(Charsets.UTF_8))
        assertEquals(300_000, back.read("[esx]/my res/stream/car.ytd").size)
    }

    @Test
    fun `a large file is streamed both ways, never held in memory as a whole`() {
        val size = 48L * 1024 * 1024
        val expected = sha256(Generated(size))
        files.writeFrom("big/model.ytd", Generated(size))
        assertEquals(size, Files.size(root.resolve("big/model.ytd")))
        assertEquals(expected, files.openRead("big/model.ytd").use { sha256(it) })

        val local = LocalFileAccess(Files.createDirectories(root.parent.parent.resolve("panel/large")).toString())
        FileAccessTransfer(files, local).copyTree("big")
        assertEquals(expected, local.openRead("big/model.ytd").use { sha256(it) })

        files.writeFrom("big/model.ytd", Generated(1024))
        assertEquals(1024L, Files.size(root.resolve("big/model.ytd")), "an existing file is overwritten in place")
        assertFalse(Files.list(root.resolve("big")).anyMatch { it.fileName.toString().endsWith(".panel-tmp") })
    }

    @Test
    fun `symlink operations check what is there`() {
        files.write("a/b.lua", "x".toByteArray())
        assertFailsWith<FileAccessException> { files.readSymlink("a/b.lua") }
        assertFailsWith<FileExistsException> { files.createSymlink("a/b.lua", "elsewhere") }
        assertFailsWith<FileMissingException> { files.openRead("a/gone.lua") }
        files.createSymlink("new/folder/link", "../../a")
        assertEquals("../../a", Files.readSymbolicLink(root.resolve("new/folder/link")).toString())
        assertEquals("x", text("new/folder/link/b.lua"))
        val strict = SshFileAccess(client(), target(), root.toString(), SymlinkPolicy.FORBIDDEN)
        assertFailsWith<UnsafePathException> { strict.createSymlink("other", "a") }
    }

    @Test
    fun `a server without a shell offers no rsync`() {
        // The embedded server runs no commands at all, like an SFTP-only account: transfers copy over SFTP.
        assertFalse(files.remoteRsync)
    }

    /** [size] bytes of a fixed pattern, generated while reading. */
    private class Generated(private val size: Long) : java.io.InputStream() {
        private var position = 0L

        override fun read(): Int = if (position >= size) -1 else (position++ * 31 % 251).toInt()

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= size) return -1
            val count = minOf(length.toLong(), size - position).toInt()
            for (i in 0 until count) buffer[offset + i] = (position++ * 31 % 251).toByte()
            return count
        }
    }

    private fun sha256(input: java.io.InputStream): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun mode(path: String) = PosixFilePermissions.toString(Files.getPosixFilePermissions(root.resolve(path)))

    companion object {
        @TempDir @JvmStatic
        lateinit var base: Path
        private lateinit var server: SshServer
        private lateinit var userKey: KeyPair
        private lateinit var ed25519: KeyPair
        private lateinit var ecdsa: KeyPair
        private var serverPort = 0

        @BeforeAll @JvmStatic
        fun start() {
            userKey = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256)
            val unencrypted: OpenSSHKeyEncryptionContext? = null
            Files.newOutputStream(base.resolve("id_ed25519")).use {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(userKey, "panel", unencrypted, it)
            }
            ed25519 = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256)
            ecdsa = KeyUtils.generateKeyPair(KeyPairProvider.ECDSA_SHA2_NISTP256, 256)
            server = SshServer.setUpDefaultServer().apply {
                host = "127.0.0.1"
                port = 0
                keyPairProvider = KeyPairProvider.wrap(ecdsa, ed25519)
                publickeyAuthenticator = PublickeyAuthenticator { user, key, _ -> user == "panel" && KeyUtils.compareKeys(key, userKey.public) }
                subsystemFactories = listOf(SftpSubsystemFactory())
                fileSystemFactory = NativeFileSystemFactory()
            }
            server.start()
            serverPort = (server.boundAddresses.first() as InetSocketAddress).port
        }

        @AfterAll @JvmStatic
        fun stop() = server.stop(true)

        private fun hostKeyOf(pair: KeyPair): HostKey = SftpConnector.hostKeyOf(pair.public)!!

        private fun client() = SshClient(KnownHostsStore(base.resolve("panel data").toString()), ProcessRunner())

        private fun target(hostKeys: List<HostKey> = listOf(hostKeyOf(ed25519), hostKeyOf(ecdsa))) =
            SshTarget("embedded", "127.0.0.1", serverPort, "panel", base.resolve("id_ed25519").toString(), hostKeys)
    }
}
