package de.topicelite.admin_panel.services.devserver

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.services.txadmin.TxAdminClient
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.springframework.stereotype.Service

/**
 * Neustart-Knöpfe der Inventar-Seiten (Items/Shops/Ankauf/Crafting) für den Testserver.
 *
 * Nur noch eine dünne Schicht über [TxAdminService]: Login, Sitzung und Protokoll liegen dort, damit
 * diese Knöpfe und die txAdmin-Seite (`/fivem/txadmin`) sich **eine** txAdmin-Sitzung teilen und
 * beide im selben Protokoll landen. Recht bleibt `canRestartTestServer`.
 */
@Service
class DevServerService(
    private val txAdminService: TxAdminService,
    private val roles: GameServerRoles,
) {

    val configured: Boolean
        get() = server()?.let(txAdminService::isConfigured) ?: false

    fun onlinePlayers(): TxAdminService.PlayerList =
        server()?.let(txAdminService::onlinePlayers) ?: TxAdminService.PlayerList(emptyList(), 0, namesHidden = false, source = "none")

    /** Startet den FXServer neu (txAdmin läuft weiter). */
    fun restartServer(by: User): TxAdminClient.ActionResult =
        server()?.let { txAdminService.restartServer(it, by) } ?: noServer

    /**
     * Startet eine einzelne Resource neu. [resource] muss vom Aufrufer bereits gegen eine
     * Positivliste geprüft sein — hier kommt niemals freier Text durch.
     */
    fun restartResource(resource: String, by: User): TxAdminClient.ActionResult =
        server()?.let { txAdminService.resourceCommand(it, TxAdminService.ResourceAction.RESTART, resource, by) } ?: noServer

    private fun server(): GameServer? = roles.server(ServerRole.WORKSHOP)

    private val noServer = TxAdminClient.ActionResult(false, "Kein Arbeitsserver eingerichtet (Einstellungen → Server).")
}
