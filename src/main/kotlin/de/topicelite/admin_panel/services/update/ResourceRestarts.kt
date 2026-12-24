package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.springframework.stereotype.Component

/** Makes the server load the new files of a resource now. The seam the update flow is tested through. */
interface ResourceRestarts {
    /** The panel can restart resources on [server] at all (txAdmin set up, not a live server). */
    fun available(server: GameServer): Boolean

    /** `null` when the commands went out, otherwise why not. */
    fun restart(server: GameServer, resource: String, by: User?): UiMessage?
}

/**
 * `refresh` first, so FXServer reads the changed manifest, then `ensure <resource>`, which starts it anew. Both go
 * through [TxAdminService.resourceCommand], which refuses live servers and logs every command.
 */
@Component
class TxAdminResourceRestarts(private val txAdmin: TxAdminService) : ResourceRestarts {
    override fun available(server: GameServer): Boolean = !server.isLive && txAdmin.isConfigured(server)

    override fun restart(server: GameServer, resource: String, by: User?): UiMessage? {
        val refresh = txAdmin.resourceCommand(server, TxAdminService.ResourceAction.REFRESH, null, by)
        if (!refresh.success) return refresh.ui ?: UiMessage("updates.error.restart", refresh.message)
        val ensure = txAdmin.resourceCommand(server, TxAdminService.ResourceAction.ENSURE, resource, by)
        if (!ensure.success) return ensure.ui ?: UiMessage("updates.error.restart", ensure.message)
        return null
    }
}
