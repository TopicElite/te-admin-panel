package de.topicelite.admin_panel.gameserver.ssh

import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.uriHost
import de.topicelite.admin_panel.i18n.UiMessage
import org.apache.sshd.sftp.client.SftpClient
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.time.Duration

class SshConnectionException(message: String, ui: UiMessage) : FileAccessException(message, ui)

/** The server presented another host key than the confirmed one: possibly somebody in between. */
class HostKeyMismatchException(alias: String) :
    FileAccessException(
        "The SSH host key of \"$alias\" does not match the confirmed one, connection aborted.",
        UiMessage("files.error.ssh.host-key-mismatch", alias),
    )

/**
 * The only place that connects to a game server over SSH: SFTP in Java for file access ([sftp]), the `ssh`
 * options of rsync ([rsyncShell]) and `ssh-keyscan`. No value ever becomes part of a command line a remote
 * shell interprets: file access runs no command on the server at all.
 */
@Component
class SshClient(
    private val knownHosts: KnownHostsStore,
    private val processes: ProcessRunner,
) {
    private val connector = SftpConnector()
    private val logger = LoggerFactory.getLogger(SshClient::class.java)

    /**
     * Runs [action] on a fresh SFTP channel to [target] and closes it again. The server must present a confirmed
     * host key ([HostKeyMismatchException] otherwise); connection problems throw [SshConnectionException].
     */
    fun <T> sftp(target: SshTarget, action: (SftpClient) -> T): T = connector.use(target, action)

    /** Like [sftp], but the channel stays open until the caller closes it: for streams read after the call. */
    fun sftpConnection(target: SshTarget): SftpConnection = connector.connect(target)

    private val rsyncAnswers = ConcurrentHashMap<SshTarget, Pair<Boolean, Long>>()

    /**
     * Whether rsync over SSH reaches [target], asked through [check] at most once per [RSYNC_ANSWER_TTL] and target:
     * a deploy asks for every transfer, the answer rarely changes. A failed [check] counts as `false` and is not kept,
     * the transfer then copies over SFTP and reports the real problem itself.
     */
    fun remoteRsync(target: SshTarget, check: () -> Boolean): Boolean {
        val now = System.nanoTime()
        rsyncAnswers[target]?.let { (answer, at) -> if (now - at < RSYNC_ANSWER_TTL.toNanos()) return answer }
        val answer = try {
            check()
        } catch (e: FileAccessException) {
            logger.warn("{}: could not check for rsync on the server, copying over SFTP: {}", target.alias, e.message)
            return false
        }
        rsyncAnswers[target] = answer to now
        return answer
    }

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

    /**
     * The global list points at the server's own file as well: `/dev/null` only exists outside Windows, and
     * ssh reads the global list without ever writing to it, so nothing but the confirmed keys is trusted.
     */
    private fun options(target: SshTarget): List<String> {
        val knownHostsFile = knownHostsOption(target)
        return listOf(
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
            "-o", "UserKnownHostsFile=$knownHostsFile",
            "-o", "GlobalKnownHostsFile=$knownHostsFile",
            "-o", "ForwardAgent=no",
            "-o", "ClearAllForwardings=yes",
        )
    }

    /** ssh splits this option at spaces and expands `%`. */
    private fun knownHostsOption(target: SshTarget): String {
        val path = knownHosts.fileFor(target).toString().replace('\\', '/').replace("%", "%%")
        return if (path.contains(' ')) "\"$path\"" else path
    }

    private companion object {
        const val KEYSCAN_WAIT_SECONDS = "8"
        val SCAN_TIMEOUT: Duration = Duration.ofSeconds(30)
        val WILDCARDS = Regex("[*?\\[\\]]")
        val RSYNC_ANSWER_TTL: Duration = Duration.ofMinutes(10)
    }
}
