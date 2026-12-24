package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategies
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/** Where a deploy request takes its files from and where it puts them. Only "delete only" has no source. */
data class DeployRoute(val source: GameServer?, val target: GameServer)

/** [ui] in the language of the reader, in English for the API. */
class DeployRouteException(val ui: UiMessage) : IllegalArgumentException(ui.toString())

/** Carrying out requests is granted per kind of the target server, like the txAdmin rights. */
object DeployRights {
    fun mayTransfer(permissions: WebUserPermissions, kind: GameServerKind?): Boolean = when (kind) {
        GameServerKind.TEST -> permissions.canTransferDeployRequestsTest
        GameServerKind.LIVE -> permissions.canTransferDeployRequestsLive
        null -> false
    }
}

/** Picks and checks source and target of deploy requests. */
@Component
class DeployRoutes(
    private val servers: GameServerService,
    private val roles: GameServerRoles,
    private val files: GameServerFiles,
    private val strategies: TransferStrategies,
) {
    /** Servers with a `resources/` folder the panel can reach. */
    fun candidates(): List<GameServer> = servers.all().filter { files.isAvailable(it, ServerRoot.RESOURCES) }

    fun find(key: ServerKey?): GameServer? = key?.let { wanted -> candidates().firstOrNull { it.key == wanted.value } }

    fun defaultSource(): GameServer? = roles.server(ServerRole.WORKSHOP)?.takeIf { it in candidates() }

    fun defaultTarget(): GameServer? = roles.server(ServerRole.DEPLOY_TARGET)?.takeIf { it in candidates() }

    /**
     * Keys as typed (the message names an unknown one as it came); blank keys take the defaults. Throws
     * [DeployRouteException] with the reason for the user.
     */
    fun resolve(sourceKey: String?, targetKey: String?, mode: DeployTransferMode): DeployRoute {
        val target = pick(targetKey, ::defaultTarget, UiMessage("deploy.route.target"))
        if (mode == DeployTransferMode.DELETE_ONLY) return DeployRoute(null, target)
        val source = pick(sourceKey, ::defaultSource, UiMessage("deploy.route.source"))
        if (source == target) throw DeployRouteException(UiMessage("deploy.route.same"))
        sharedFolder(source, target)?.let {
            throw DeployRouteException(UiMessage("deploy.route.overlap", it))
        }
        return DeployRoute(source, target)
    }

    /**
     * The `resources/` folder two servers share (same folder or one inside the other), or `null`. A server that
     * cannot be reached right now counts as no overlap: the transfer checks again before it touches anything.
     */
    fun sharedFolder(source: GameServer, target: GameServer): String? = runCatching {
        strategies.overlap(files.open(source, ServerRoot.RESOURCES), files.open(target, ServerRoot.RESOURCES))
    }.getOrNull()

    /**
     * Whether a stored request can never be transferred because source and target are the same server or name
     * the same folder. Only compares the settings, never connects: the deploy list asks this for every row.
     */
    fun sameFolder(source: GameServer?, target: GameServer?): Boolean {
        if (source == null || target == null) return false
        if (source.id != null && source.id == target.id) return true
        val from = files.location(source, ServerRoot.RESOURCES).trimEnd('/') + "/"
        val to = files.location(target, ServerRoot.RESOURCES).trimEnd('/') + "/"
        return from.startsWith(to) || to.startsWith(from)
    }

    /** The route of generated files: from the workshop server to the default target. */
    fun publishing(): DeployRoute = resolve(null, null, DeployTransferMode.COPY)

    private fun pick(key: String?, default: () -> GameServer?, label: UiMessage): GameServer {
        if (key.isNullOrBlank()) {
            return default() ?: throw DeployRouteException(UiMessage("deploy.route.no-default", label))
        }
        return find(ServerKey.parse(key)) ?: throw DeployRouteException(UiMessage("deploy.route.unknown", label, key))
    }
}
