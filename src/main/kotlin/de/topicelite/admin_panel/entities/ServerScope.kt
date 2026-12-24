package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.i18n.Translatable

/** On which game servers a group applies. Texts: `server-scope.<name>`. */
enum class ServerScope : Translatable {
    /** Every server; what groups did before they had a scope. */
    ALL,
    LIVE,
    TEST,
    /** Only the servers listed in [ServerScoped.scopeServerIds]. */
    SERVERS,
    ;

    override val labelKey: String get() = "server-scope." + name.lowercase()
}

/**
 * A group whose rights apply only on some servers (tool group, IC menu group, FiveM group). The bridge request
 * tells which server asks; a check without a server (the panel itself) is never restricted.
 */
interface ServerScoped {
    var serverScope: ServerScope
    var scopeServerIds: MutableSet<Long>

    fun appliesOn(server: GameServer?): Boolean {
        if (server == null) return true
        return when (serverScope) {
            ServerScope.ALL -> true
            ServerScope.LIVE -> server.isLive
            ServerScope.TEST -> !server.isLive
            ServerScope.SERVERS -> server.id != null && server.id in scopeServerIds
        }
    }

    /** Sets scope and servers together; the list only counts for [ServerScope.SERVERS] and is cleared otherwise. */
    fun changeScope(scope: ServerScope, serverIds: Collection<Long>) {
        serverScope = scope
        scopeServerIds.clear()
        if (scope == ServerScope.SERVERS) scopeServerIds.addAll(serverIds)
    }
}

/** `null` when the group does not apply on [server], so a caller can use it like a missing group. */
fun <T : ServerScoped> T?.on(server: GameServer?): T? = this?.takeIf { it.appliesOn(server) }
