package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.services.fivem.BridgeOrigin

/** Encrypted values of a server. Set and cleared separately, never sent back to the browser. Texts: `server.secret.<name>`. */
enum class GameServerSecret : Translatable {
    TXADMIN_PASSWORD {
        override fun get(server: GameServer) = server.txAdminPasswordCipher
        override fun set(server: GameServer, cipher: String?) { server.txAdminPasswordCipher = cipher }
        override fun recipient(server: GameServer) = server.txAdminUrl.orEmpty()
    },
    DATABASE_PASSWORD {
        override fun get(server: GameServer) = server.databasePasswordCipher
        override fun set(server: GameServer, cipher: String?) { server.databasePasswordCipher = cipher }
        override fun recipient(server: GameServer) = "${server.databaseHost}:${server.databasePort}"
    },
    BRIDGE_KEY {
        override fun get(server: GameServer) = server.bridgeKeyCipher
        override fun set(server: GameServer, cipher: String?) { server.bridgeKeyCipher = cipher }
        override fun recipient(server: GameServer) = server.bridgeUrl.orEmpty()
    };

    override val labelKey: String get() = "server.secret." + name.lowercase().replace('_', '-')

    abstract fun get(server: GameServer): String?
    abstract fun set(server: GameServer, cipher: String?)

    /** The address the secret is sent to; a new address must not inherit the secret. */
    abstract fun recipient(server: GameServer): String

    fun isSet(server: GameServer): Boolean = !get(server).isNullOrEmpty()
}

/** Input of the server form. A blank secret keeps the stored one. Bound by Spring from form fields. */
data class GameServerForm(
    val name: String = "",
    val kind: GameServerKind = GameServerKind.TEST,
    val sortOrder: Int = 0,
    val primaryServer: Boolean = false,
    val fileAccess: FileAccessType = FileAccessType.NONE,
    val sshHost: String = "",
    val sshPort: Int = GameServer.DEFAULT_SSH_PORT,
    val sshUser: String = "",
    val sshKeyPath: String = "",
    val resourcesPath: String = "",
    val dataPath: String = "",
    val txAdminProfilePath: String = "",
    val txAdminUrl: String = "",
    val txAdminUser: String = "",
    val fxServerUrl: String = "",
    val databaseHost: String = "",
    val databasePort: Int = GameServer.DEFAULT_DATABASE_PORT,
    val databaseName: String = "",
    val databaseUser: String = "",
    val bridgeUrl: String = "",
    /** Addresses or networks the bridge may also send from (comma separated); blank = only the bridge host. */
    val bridgeAllowedSources: String = "",
    /** Zone of the game database's wall clock; blank = system time zone. */
    val gameDbTimeZone: String = "",
    val txAdminPassword: String = "",
    val databasePassword: String = "",
    val bridgeKey: String = "",
) {
    fun secret(secret: GameServerSecret): String = when (secret) {
        GameServerSecret.TXADMIN_PASSWORD -> txAdminPassword
        GameServerSecret.DATABASE_PASSWORD -> databasePassword
        GameServerSecret.BRIDGE_KEY -> bridgeKey
    }

    /** Everything except key, host keys and secrets. */
    fun applyTo(server: GameServer) {
        server.name = name.trim()
        server.kind = kind
        server.sortOrder = sortOrder
        server.fileAccess = fileAccess
        server.sshHost = filled(sshHost)
        server.sshPort = sshPort
        server.sshUser = filled(sshUser)
        server.sshKeyPath = filled(sshKeyPath)
        server.resourcesPath = folder(resourcesPath)
        server.dataPath = folder(dataPath)
        server.txAdminProfilePath = folder(txAdminProfilePath)
        server.txAdminUrl = filled(txAdminUrl)?.trimEnd('/')
        server.txAdminUser = filled(txAdminUser)
        server.fxServerUrl = filled(fxServerUrl)?.trimEnd('/')
        server.databaseHost = filled(databaseHost)
        server.databasePort = databasePort
        server.databaseName = filled(databaseName)
        server.databaseUser = filled(databaseUser)
        server.bridgeUrl = filled(bridgeUrl)?.trimEnd('/')
        server.bridgeAllowedSources = BridgeOrigin.entries(bridgeAllowedSources).distinct().joinToString(", ").takeIf { it.isNotEmpty() }
        server.gameDbTimeZone = filled(gameDbTimeZone)
    }

    private fun filled(value: String): String? = value.trim().takeIf { it.isNotEmpty() }

    private fun folder(value: String): String? = filled(value)?.replace('\\', '/')?.trimEnd('/')

    override fun toString(): String = "GameServerForm($name)"

    companion object {
        fun of(server: GameServer) = GameServerForm(
            name = server.name,
            kind = server.kind,
            sortOrder = server.sortOrder,
            primaryServer = server.primaryServer,
            fileAccess = server.fileAccess,
            sshHost = server.sshHost.orEmpty(),
            sshPort = server.sshPort,
            sshUser = server.sshUser.orEmpty(),
            sshKeyPath = server.sshKeyPath.orEmpty(),
            resourcesPath = server.resourcesPath.orEmpty(),
            dataPath = server.dataPath.orEmpty(),
            txAdminProfilePath = server.txAdminProfilePath.orEmpty(),
            txAdminUrl = server.txAdminUrl.orEmpty(),
            txAdminUser = server.txAdminUser.orEmpty(),
            fxServerUrl = server.fxServerUrl.orEmpty(),
            databaseHost = server.databaseHost.orEmpty(),
            databasePort = server.databasePort,
            databaseName = server.databaseName.orEmpty(),
            databaseUser = server.databaseUser.orEmpty(),
            bridgeUrl = server.bridgeUrl.orEmpty(),
            bridgeAllowedSources = server.bridgeAllowedSources.orEmpty(),
            gameDbTimeZone = server.gameDbTimeZone.orEmpty(),
        )
    }
}
