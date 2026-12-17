package de.topicelite.admin_panel.services.devserver

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.services.txadmin.TxAdminClient
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.springframework.stereotype.Service

/**
 * Test server restart buttons of the inventory pages (items, shops, buyback, crafting).
 *
 * Thin layer over [TxAdminService], which owns login, session and audit log, so these buttons and the
 * txAdmin page share **one** txAdmin session and the same log.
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

    /** Restarts the FXServer; txAdmin keeps running. */
    fun restartServer(by: User): TxAdminClient.ActionResult =
        server()?.let { txAdminService.restartServer(it, by) } ?: noServer

    /** [resource] must already be checked against an allowlist by the caller; never pass free text. */
    fun restartResource(resource: String, by: User): TxAdminClient.ActionResult =
        server()?.let { txAdminService.resourceCommand(it, TxAdminService.ResourceAction.RESTART, resource, by) } ?: noServer

    private fun server(): GameServer? = roles.server(ServerRole.WORKSHOP)

    private val noServer = TxAdminClient.ActionResult(false, "Kein Arbeitsserver eingerichtet (Einstellungen → Server).")
}
