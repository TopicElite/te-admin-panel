package de.topicelite.admin_panel.gameserver.ssh

import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.uriHost
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.deploy.SshOutputLog
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Duration

class SshConnectionException(message: String, ui: UiMessage) : FileAccessException(message, ui)

/** The server presented another host key than the confirmed one: possibly somebody in between. */
class HostKeyMismatchException(alias: String) :
    FileAccessException(
        "The SSH host key of \"$alias\" does not match the confirmed one, connection aborted.",
        UiMessage("files.error.ssh.host-key-mismatch", alias),
    )

/** Scripts under `resources/ssh/`. They are constants: values only ever arrive on stdin. */
enum class RemoteScript(vararg fileNames: String) {
    PROBE("probe.sh"),
    LIST("list.sh"),
    READ("read.sh"),
    WRITE("make-folders.sh", "write.sh"),
    DELETE("delete.sh"),
    FOLDERS("make-folders.sh", "folders.sh"),
    ADOPT("adopt.sh");

    val text: String = fileNames.joinToString("\n") { RemoteScript::class.java.getResource("/ssh/$it")!!.readText() }.replace("\r\n", "\n")
}

/**
 * The only place that builds and starts `ssh` and `ssh-keyscan`.
 *
 * Arguments of a [RemoteScript] are sent NUL-terminated on stdin, followed by the content. No value
 * ever becomes part of a command line the remote shell interprets.
 */
@Component
class SshClient(
    private val knownHosts: KnownHostsStore,
    private val processes: ProcessRunner,
) {
    private val logger = LoggerFactory.getLogger(SshClient::class.java)

    /** Exit codes of the script are passed on; connection problems throw. */
    fun run(
        target: SshTarget,
        script: RemoteScript,
        arguments: List<String>,
        content: ByteArray = ByteArray(0),
        timeout: Duration = DEFAULT_TIMEOUT,
    ): ProcessResult {
        val result = try {
            processes.run(command(target, script), stdin(arguments, content), timeout)
        } catch (_: ProcessTimeoutException) {
            throw SshConnectionException("SSH connection to \"${target.alias}\" timed out.", UiMessage("files.error.ssh.timeout", target.alias))
        } catch (e: IOException) {
            throw SshConnectionException("ssh cannot be started: ${e.message}", UiMessage("files.error.ssh.no-ssh", e.message.orEmpty()))
        }
        result.stderr.lineSequence().forEach { SshOutputLog.log(logger, "ssh ${target.alias} $script", it) }
        if (result.exitCode == CONNECTION_FAILED) throw connectionProblem(target, result.stderr)
        return result
    }

    fun command(target: SshTarget, script: RemoteScript): List<String> =
        listOf("ssh") + options(target) + listOf("-l", target.user, "--", target.host, "bash -c " + singleQuoted(script.text))

    /** Value for `rsync -e`; rsync splits it at spaces and understands single quotes. */
    fun rsyncShell(target: SshTarget): String =
        (listOf("ssh") + options(target)).joinToString(" ") { if (it.contains(' ') || it.contains('"')) "'$it'" else it }

    /**
     * Remote side of an rsync transfer. [absolutePath] must come from a checked `FileAccess.locate`.
     * Even with `--protect-args` the remote rsync expands wildcards: `[esx]` would also match a folder `e`.
     */
    fun rsyncPath(target: SshTarget, absolutePath: String): String =
        "${target.user}@${uriHost(target.host)}:" + absolutePath.replace(WILDCARDS) { "\\" + it.value }

    /**
     * Host keys the server presents right now, **unverified**: the person has to compare the
     * fingerprint before they are stored.
     */
    fun scanHostKeys(host: String, port: Int): List<HostKey> {
        SshTarget.problem(host, port, user = "scan", keyPath = "/scan")?.let { throw FileAccessException("Invalid SSH host or port ($host:$port): ${it.key}") }
        val result = try {
            processes.run(listOf("ssh-keyscan", "-T", KEYSCAN_WAIT_SECONDS, "-p", port.toString(), "--", host), ByteArray(0), SCAN_TIMEOUT)
        } catch (e: IOException) {
            throw SshConnectionException("ssh-keyscan failed: ${e.message}", UiMessage("files.error.ssh.keyscan-failed", e.message.orEmpty()))
        }
        val keys = HostKey.parseKeyscan(result.stdout.toString(Charsets.UTF_8))
        if (keys.isEmpty()) throw SshConnectionException("$host:$port returned no host key", UiMessage("files.error.ssh.no-host-key", "$host:$port"))
        return keys
    }

    private fun options(target: SshTarget): List<String> = listOf(
        "-F", "none",
        "-i", target.keyPath,
        "-p", target.port.toString(),
        "-o", "IdentitiesOnly=yes",
        "-o", "BatchMode=yes",
        "-o", "ConnectTimeout=10",
        "-o", "ServerAliveInterval=15",
        "-o", "StrictHostKeyChecking=yes",
        "-o", "UpdateHostKeys=no",
        "-o", "CheckHostIP=no",
        "-o", "HostKeyAlias=${KnownHostsStore.aliasOf(target)}",
        "-o", "UserKnownHostsFile=${knownHostsOption(target)}",
        "-o", "GlobalKnownHostsFile=/dev/null",
        "-o", "ForwardAgent=no",
        "-o", "ClearAllForwardings=yes",
    )

    /** ssh splits this option at spaces and expands `%`. */
    private fun knownHostsOption(target: SshTarget): String {
        val path = knownHosts.fileFor(target).toString().replace('\\', '/').replace("%", "%%")
        return if (path.contains(' ')) "\"$path\"" else path
    }

    private fun stdin(arguments: List<String>, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        arguments.forEach { argument ->
            require('\u0000' !in argument) { "NUL in an ssh argument" }
            out.write(argument.toByteArray(Charsets.UTF_8))
            out.write(0)
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun connectionProblem(target: SshTarget, stderr: String): FileAccessException {
        if (HOST_KEY_MESSAGES.any { stderr.contains(it) }) return HostKeyMismatchException(target.alias)
        val reason = stderr.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
        return SshConnectionException("SSH connection to \"${target.alias}\" failed. $reason".trim(), UiMessage("files.error.ssh.failed", target.alias, reason))
    }

    private fun singleQuoted(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private companion object {
        /** Exit code of ssh itself when it cannot connect; any other code comes from the script. */
        const val CONNECTION_FAILED = 255
        const val KEYSCAN_WAIT_SECONDS = "8"
        val DEFAULT_TIMEOUT: Duration = Duration.ofSeconds(30)
        val SCAN_TIMEOUT: Duration = Duration.ofSeconds(30)
        val WILDCARDS = Regex("[*?\\[\\]]")
        val HOST_KEY_MESSAGES = listOf("Host key verification failed", "REMOTE HOST IDENTIFICATION HAS CHANGED")
    }
}
