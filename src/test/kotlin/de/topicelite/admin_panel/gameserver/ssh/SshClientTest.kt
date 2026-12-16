package de.topicelite.admin_panel.gameserver.ssh

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SshClientTest {

    private class FakeProcesses(private val answer: ProcessResult) : ProcessRunner() {
        var command: List<String> = emptyList()
        var stdin: ByteArray = ByteArray(0)

        override fun run(command: List<String>, stdin: ByteArray, timeout: Duration): ProcessResult {
            this.command = command
            this.stdin = stdin
            return answer
        }
    }

    @TempDir lateinit var dataDir: Path

    private val hostKey = HostKey("ssh-ed25519", ED25519)
    private val target = SshTarget("test", "192.0.2.5", 2222, "deploy", "/ssh/id_ed25519", listOf(hostKey))

    private fun result(exitCode: Int, stderr: String = "", stdout: String = "") = ProcessResult(exitCode, stdout.toByteArray(), stderr)

    private fun client(processes: ProcessRunner = FakeProcesses(result(0))) = SshClient(KnownHostsStore(dataDir.toString()), processes)

    @Test
    fun `the command checks the host key strictly against the own file and reads no other configuration`() {
        val command = client().command(target, RemoteScript.READ)
        val options = command.windowed(2).filter { it[0] == "-o" }.map { it[1] }
        assertContains(options, "StrictHostKeyChecking=yes")
        assertContains(options, "HostKeyAlias=game-server-test")
        assertContains(options, "GlobalKnownHostsFile=/dev/null")
        assertContains(options, "UpdateHostKeys=no")
        assertContains(options, "BatchMode=yes")
        assertTrue(options.any { it.startsWith("UserKnownHostsFile=") && it.contains("ssh/test.known_hosts") })
        assertEquals("none", command[command.indexOf("-F") + 1])
        assertEquals(listOf("-l", "deploy", "--", "192.0.2.5"), command.subList(command.indexOf("-l"), command.size - 1))
        assertFalse(command.any { it.contains("accept-new") || it.contains("StrictHostKeyChecking=no") })
    }

    @Test
    fun `the remote command is the same for every value, values travel on stdin`() {
        val processes = FakeProcesses(result(0))
        val evil = "/srv/\$(reboot)'; rm -rf / #"
        client(processes).run(target, RemoteScript.WRITE, listOf(evil, "sha", "UPSERT", ""), "content".toByteArray())
        val first = processes.command
        assertFalse(first.joinToString(" ").contains("reboot"))
        assertEquals("$evil\u0000sha\u0000UPSERT\u0000\u0000content", processes.stdin.toString(Charsets.UTF_8))

        client(processes).run(target, RemoteScript.WRITE, listOf("/other", "", "", ""))
        assertEquals(first, processes.command)
    }

    @Test
    fun `NUL in an argument is refused`() {
        assertFailsWith<IllegalArgumentException> { client().run(target, RemoteScript.READ, listOf("a\u0000b", "1")) }
    }

    @Test
    fun `scripts are plain LF without single quotes`() {
        RemoteScript.entries.forEach { script ->
            assertFalse(script.text.contains('\r'), script.name)
            assertFalse(script.text.contains('\''), "${script.name}: single quotes would need escaping")
        }
    }

    @Test
    fun `a changed host key is told apart from other connection problems`() {
        val changed = FakeProcesses(result(255, "@@@ WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED! @@@\nHost key verification failed."))
        assertFailsWith<HostKeyMismatchException> { client(changed).run(target, RemoteScript.READ, listOf("/a", "1")) }
        val refused = FakeProcesses(result(255, "ssh: connect to host 192.0.2.5 port 2222: Connection refused"))
        val error = assertFailsWith<SshConnectionException> { client(refused).run(target, RemoteScript.READ, listOf("/a", "1")) }
        assertContains(error.message!!, "Connection refused")
        assertEquals(44, client(FakeProcesses(result(44))).run(target, RemoteScript.READ, listOf("/a", "1")).exitCode)
    }

    @Test
    fun `known hosts follow the confirmed keys`() {
        val store = KnownHostsStore(dataDir.toString())
        val file = store.fileFor(target)
        assertEquals("game-server-test ssh-ed25519 $ED25519\n", Files.readString(file))
        Files.writeString(file, "game-server-test ssh-ed25519 AAAAforged\n")
        assertEquals("game-server-test ssh-ed25519 $ED25519\n", Files.readString(store.fileFor(target)))
        assertFailsWith<HostKeyNotConfirmedException> { store.fileFor(target.copy(hostKeys = emptyList())) }
    }

    @Test
    fun `rsync uses the same options and brackets IPv6 hosts`() {
        val shell = client().rsyncShell(target)
        assertTrue(shell.startsWith("ssh -F none"))
        assertContains(shell, "StrictHostKeyChecking=yes")
        assertEquals("""deploy@192.0.2.5:/srv/\[esx\]/a\*b\?""", client().rsyncPath(target, "/srv/[esx]/a*b?"))
        assertEquals("deploy@[fe80::1]:/srv/x", client().rsyncPath(target.copy(host = "fe80::1"), "/srv/x"))
    }

    @Test
    fun `values that could be options or split into several arguments are refused`() {
        listOf("-oProxyCommand=x", "host name", "host;ls", "", "user@host", "host/path").forEach { host ->
            assertFailsWith<IllegalArgumentException>(host) { target.copy(host = host) }
        }
        listOf("-l", "a b", "", "a;b", "a@b").forEach { user -> assertFailsWith<IllegalArgumentException>(user) { target.copy(user = user) } }
        listOf("relative", "/with space", "/quo'te", "/per%cent", "/dollar\$HOME", "-i").forEach { path ->
            assertFailsWith<IllegalArgumentException>(path) { target.copy(keyPath = path) }
        }
        listOf(0, 65536, -1).forEach { port -> assertFailsWith<IllegalArgumentException> { target.copy(port = port) } }
        assertFailsWith<IllegalArgumentException> { target.copy(alias = "../x") }
    }

    @Test
    fun `keyscan output is parsed, comments and broken lines are dropped`() {
        val scan = FakeProcesses(result(0, stdout = "# 192.0.2.5:2222 SSH-2.0-OpenSSH\n[192.0.2.5]:2222 ssh-ed25519 $ED25519\n[192.0.2.5]:2222 ssh-rsa $ED25519\nrubbish\n"))
        assertEquals(listOf(hostKey), client(scan).scanHostKeys("192.0.2.5", 2222))
        assertEquals(listOf("ssh-keyscan", "-T", "8", "-p", "2222", "--", "192.0.2.5"), scan.command)
        assertFailsWith<SshConnectionException> { client(FakeProcesses(result(1))).scanHostKeys("192.0.2.5", 2222) }
        assertFailsWith<RuntimeException> { client().scanHostKeys("-oProxyCommand=x", 22) }
    }

    @Test
    fun `host keys keep their type and fingerprint`() {
        assertEquals("SHA256:", hostKey.fingerprint.take(7))
        assertEquals(listOf(hostKey), HostKey.parseStored(HostKey.format(listOf(hostKey))))
        assertEquals(emptyList(), HostKey.parseStored(null))
        assertFailsWith<IllegalArgumentException> { HostKey.parseStored("ssh-ed25519 not-base64!") }
        assertFailsWith<IllegalArgumentException> { HostKey.parseStored("ssh-rsa $ED25519") }
        assertFailsWith<IllegalArgumentException> { HostKey.parseStored("command=\"x\" ssh-ed25519 $ED25519") }
    }

    private companion object {
        const val ED25519 = "AAAAC3NzaC1lZDI1NTE5AAAAIOMqqnkVzrm0SdG6UOoqKLsabgH5C9okWi0dh2l9GKJl"
    }
}
