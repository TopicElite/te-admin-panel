package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import de.topicelite.admin_panel.repositories.TxAdminConfigFileRepository
import de.topicelite.admin_panel.repositories.TxAdminConfigRevisionRepository
import org.springframework.stereotype.Component

/**
 * Config files and their history go with the server, so that a later server with the same name never
 * inherits shares. The action log stays: the database only clears its reference.
 */
@Component
class TxAdminServerCleanup(
    private val files: TxAdminConfigFileRepository,
    private val revisions: TxAdminConfigRevisionRepository,
) : GameServerDeletionListener {

    override fun beforeDelete(server: GameServer) {
        val owned = files.findAllByServerId(server.id!!)
        owned.forEach { revisions.deleteAllByFileId(it.id!!) }
        files.deleteAll(owned)
        files.flush()
    }
}
