package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import de.topicelite.admin_panel.settings.SecretCipher
import de.topicelite.admin_panel.settings.SecretDecryptionException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** Access to one txAdmin, with the password in plain text: never log it, never hand it to a template. */
data class TxAdminConnection(
    val serverKey: String,
    val serverName: String,
    val url: String,
    val user: String,
    val password: String,
) {
    val isConfigured: Boolean get() = url.isNotBlank() && user.isNotBlank() && password.isNotBlank()

    override fun toString(): String = "TxAdminConnection($serverKey)"
}

/** A host as it stands in a URI: an IPv6 address in brackets. */
fun uriHost(host: String): String = if (host.contains(':')) "[$host]" else host

/** Connection to the game database of a server, with the password in plain text. */
data class DatabaseConnection(val host: String, val port: Int, val database: String, val user: String, val password: String) {
    /** JDBC URL without options. */
    val jdbcAddress: String get() = "jdbc:mysql://${uriHost(host)}:$port/$database"

    override fun toString(): String = "DatabaseConnection($host:$port/$database)"
}

/** The HTTP bridge of a server (base resource), with the key in plain text. */
data class BridgeConnection(val url: String, val key: String) {
    val isConfigured: Boolean get() = url.isNotBlank() && key.isNotBlank()

    override fun toString(): String = "BridgeConnection($url)"
}

/** Turns the stored columns of a [GameServer] into usable connections. The only place that decrypts them. */
@Component
class GameServerConnections(private val cipher: SecretCipher) {
    private val logger = LoggerFactory.getLogger(GameServerConnections::class.java)

    fun txAdmin(server: GameServer): TxAdminConnection = TxAdminConnection(
        serverKey = server.key,
        serverName = server.name,
        url = server.txAdminUrl.orEmpty().trimEnd('/'),
        user = server.txAdminUser.orEmpty(),
        password = reveal(server, server.txAdminPasswordCipher),
    )

    /** `null` when host, user or key are missing. Host keys may still be unconfirmed. */
    fun ssh(server: GameServer): SshTarget? {
        val host = server.sshHost ?: return null
        val user = server.sshUser ?: return null
        val keyPath = server.sshKeyPath ?: return null
        return SshTarget(server.key, host, server.sshPort, user, keyPath, HostKey.parseStored(server.sshHostKeys))
    }

    fun database(server: GameServer): DatabaseConnection? {
        val host = server.databaseHost ?: return null
        val database = server.databaseName ?: return null
        val user = server.databaseUser ?: return null
        return DatabaseConnection(host, server.databasePort, database, user, reveal(server, server.databasePasswordCipher))
    }

    fun bridge(server: GameServer): BridgeConnection =
        BridgeConnection(server.bridgeUrl.orEmpty().trimEnd('/'), reveal(server, server.bridgeKeyCipher))

    fun conceal(plain: String): String = cipher.encrypt(plain)

    private fun reveal(server: GameServer, stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        return try {
            cipher.decrypt(stored)
        } catch (e: SecretDecryptionException) {
            logger.error("A secret of server {} cannot be decrypted ({}); treating it as unset", server.key, e.message)
            ""
        }
    }
}
