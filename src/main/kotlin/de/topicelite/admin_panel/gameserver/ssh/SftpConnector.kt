package de.topicelite.admin_panel.gameserver.ssh

import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.i18n.UiMessage
import org.apache.sshd.client.SshClient as MinaClient
import org.apache.sshd.client.auth.pubkey.UserAuthPublicKeyFactory
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver
import org.apache.sshd.client.keyverifier.ServerKeyVerifier
import org.apache.sshd.client.session.ClientSession
import org.apache.sshd.common.config.keys.FilePasswordProvider
import org.apache.sshd.common.config.keys.PublicKeyEntry
import org.apache.sshd.common.keyprovider.FileKeyPairProvider
import org.apache.sshd.common.keyprovider.KeyIdentityProvider
import org.apache.sshd.common.kex.KexProposalOption
import org.apache.sshd.common.kex.extension.KexExtensionHandler
import org.apache.sshd.common.session.Session
import org.apache.sshd.core.CoreModuleProperties
import org.apache.sshd.sftp.client.SftpClient
import org.apache.sshd.sftp.client.SftpClientFactory
import org.apache.sshd.sftp.client.SftpVersionSelector
import java.io.Closeable
import java.net.SocketAddress
import java.nio.file.Path
import java.security.PublicKey
import java.time.Duration
import java.util.concurrent.atomic.AtomicReference

/**
 * Opens an SFTP channel in Java (Apache MINA SSHD): no `ssh` process and no shell on the server, so it also
 * works against the OpenSSH server of Windows. Every call gets its own client and session, like one `ssh` call
 * before; nothing stays open between two file operations, except a stream that is still being read ([connect]).
 *
 * The server must present one of the confirmed [SshTarget.hostKeys], nothing else is read: no `~/.ssh/config`,
 * no `known_hosts`, no agent, only the key file of the target.
 */
internal class SftpConnector {

    fun <T> use(target: SshTarget, action: (SftpClient) -> T): T = connect(target).use { it.perform(action) }

    /**
     * An SFTP channel that stays open until [SftpConnection.close]: for a stream the caller reads after this
     * call returned. Everything else goes through [use].
     */
    fun connect(target: SshTarget): SftpConnection {
        if (target.hostKeys.isEmpty()) throw HostKeyNotConfirmedException(target.alias)
        val verifier = ConfirmedKeys(target.hostKeys)
        val client = client(target, verifier)
        try {
            client.start()
            val sftp = try {
                open(client, target)
            } catch (e: Exception) {
                throw connectionProblem(target, verifier, e)
            }
            return SftpConnection(client, sftp) { connectionProblem(target, verifier, it) }
        } catch (e: Throwable) {
            client.stop()
            throw e
        }
    }

    private fun open(client: MinaClient, target: SshTarget): SftpClient {
        val session = client.connect(target.user, target.host, target.port).verify(CONNECT_TIMEOUT).session
        try {
            session.setKeyIdentityProvider(FileKeyPairProvider(Path.of(target.keyPath)))
            session.auth().verify(AUTH_TIMEOUT)
            // Version 3 like OpenSSH (also on Windows): numeric owners, the same answers everywhere. The session
            // belongs to this one SFTP channel and closes with it.
            return SftpClientFactory.instance().createSftpClient(session, SftpVersionSelector.MINIMUM).singleSessionInstance()
        } catch (e: Exception) {
            session.close(true)
            throw e
        }
    }

    private fun client(target: SshTarget, verifier: ConfirmedKeys): MinaClient = MinaClient.setUpDefaultClient().apply {
        hostConfigEntryResolver = HostConfigEntryResolver.EMPTY
        keyIdentityProvider = KeyIdentityProvider.EMPTY_KEYS_PROVIDER
        filePasswordProvider = FilePasswordProvider.EMPTY
        userAuthFactories = listOf(UserAuthPublicKeyFactory.INSTANCE)
        serverKeyVerifier = verifier
        kexExtensionHandler = OfferConfirmedHostKeys(kexExtensionHandler ?: object : KexExtensionHandler {}, target.hostKeys)
        CoreModuleProperties.IO_CONNECT_TIMEOUT.set(this, CONNECT_TIMEOUT)
        CoreModuleProperties.AUTH_TIMEOUT.set(this, AUTH_TIMEOUT)
        CoreModuleProperties.IDLE_TIMEOUT.set(this, IDLE_TIMEOUT)
        CoreModuleProperties.HEARTBEAT_INTERVAL.set(this, HEARTBEAT)
    }

    private fun connectionProblem(target: SshTarget, verifier: ConfirmedKeys, cause: Exception): RuntimeException {
        if (cause is FileAccessException) return cause
        if (verifier.refused.get() != null) return HostKeyMismatchException(target.alias)
        val reason = generateSequence(cause as Throwable) { it.cause }.mapNotNull { it.message?.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
        if (cause is java.util.concurrent.TimeoutException || reason.contains("timeout", ignoreCase = true)) {
            return SshConnectionException("SSH connection to \"${target.alias}\" timed out. $reason".trim(), UiMessage("files.error.ssh.timeout", target.alias))
        }
        return SshConnectionException("SSH connection to \"${target.alias}\" failed. $reason".trim(), UiMessage("files.error.ssh.failed", target.alias, reason))
    }

    /**
     * Offers the server only host key algorithms of confirmed key types. ssh does the same with a `known_hosts` entry;
     * without it a server with an ECDSA and an Ed25519 key could present the one that was not confirmed and the
     * connection would fail as a changed key. Only the host key list of the own proposal changes: the signatures
     * for the login with the user key stay as they are. Everything else goes to the library's own handler.
     */
    private class OfferConfirmedHostKeys(private val inner: KexExtensionHandler, private val confirmed: List<HostKey>) :
        KexExtensionHandler by inner {
        override fun handleKexInitProposal(session: Session, initiator: Boolean, proposal: MutableMap<KexProposalOption, String>) {
            inner.handleKexInitProposal(session, initiator, proposal)
            if (initiator) proposal[KexProposalOption.SERVERKEYS]?.let { proposal[KexProposalOption.SERVERKEYS] = confirmedHostKeyAlgorithms(it, confirmed) }
        }
    }

    /** Accepts exactly the confirmed keys and remembers a refused one, to tell a changed key from other problems. */
    private class ConfirmedKeys(private val confirmed: List<HostKey>) : ServerKeyVerifier {
        val refused = AtomicReference<HostKey?>()

        override fun verifyServerKey(session: ClientSession, remoteAddress: SocketAddress, serverKey: PublicKey): Boolean {
            val presented = hostKeyOf(serverKey)
            if (presented != null && presented in confirmed) return true
            refused.set(presented ?: HostKey("unknown", ""))
            return false
        }
    }

    companion object {
        private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)
        private val AUTH_TIMEOUT: Duration = Duration.ofSeconds(20)
        private val IDLE_TIMEOUT: Duration = Duration.ofMinutes(2)
        private val HEARTBEAT: Duration = Duration.ofSeconds(15)
        private val RSA_SIGNATURES = setOf("ssh-rsa", "rsa-sha2-256", "rsa-sha2-512")

        /** A key in `known_hosts` notation, as [HostKey] stores it. */
        fun hostKeyOf(key: PublicKey): HostKey? {
            val entry = runCatching { PublicKeyEntry.toString(key) }.getOrNull() ?: return null
            val parts = entry.trim().split(' ')
            return if (parts.size >= 2) HostKey(parts[0], parts[1]) else null
        }

        /** Key type a host key algorithm signs with: the RSA signatures all use an `ssh-rsa` key. */
        fun keyTypeOf(signature: String): String = if (signature in RSA_SIGNATURES) "ssh-rsa" else signature

        /**
         * The comma-separated host key algorithms of a proposal, reduced to confirmed key types in the same order.
         * Certificates are never offered: the person confirmed plain keys. Nothing left = unchanged, the connection
         * then fails as a changed key.
         */
        fun confirmedHostKeyAlgorithms(offered: String, confirmed: List<HostKey>): String {
            val types = confirmed.map { it.type }.toSet()
            val kept = offered.split(',').filter { !it.contains("-cert-") && keyTypeOf(it) in types }
            return if (kept.isEmpty()) offered else kept.joinToString(",")
        }
    }
}

/** One client, its session and one SFTP channel; closing it closes all three. */
class SftpConnection internal constructor(
    private val client: MinaClient,
    val sftp: SftpClient,
    private val problem: (Exception) -> RuntimeException,
) : Closeable {

    /** Runs [action] on the channel; an SSH failure on the way becomes the same exception as a failed connect. */
    fun <T> perform(action: (SftpClient) -> T): T = try {
        action(sftp)
    } catch (e: org.apache.sshd.common.SshException) {
        throw problem(e)
    }

    override fun close() {
        try {
            sftp.close()
        } finally {
            client.stop()
        }
    }
}
