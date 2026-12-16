package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import de.topicelite.admin_panel.gameserver.files.SshFileAccess
import de.topicelite.admin_panel.gameserver.files.SymlinkPolicy
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import org.springframework.stereotype.Component

/** The folders of a server the panel works in. */
enum class ServerRoot(val path: (GameServer) -> String?) {
    RESOURCES({ it.resourcesPath }),
    DATA({ it.effectiveDataPath }),
    TXADMIN_PROFILE({ it.effectiveTxAdminProfilePath }),
}

/** Opens the files of a server, wherever they are. */
@Component
class GameServerFiles(
    private val connections: GameServerConnections,
    private val ssh: SshClient,
) {
    /** Configured, without trying to reach it. */
    fun isAvailable(server: GameServer, root: ServerRoot): Boolean = root.path(server) != null && when (server.fileAccess) {
        FileAccessType.NONE -> false
        FileAccessType.LOCAL -> true
        FileAccessType.SSH -> connections.ssh(server)?.hostKeys?.isNotEmpty() == true
    }

    fun open(server: GameServer, root: ServerRoot, symlinks: SymlinkPolicy = SymlinkPolicy.INSIDE_ROOT): FileAccess {
        val path = root.path(server) ?: throw notConfigured(server)
        return when (server.fileAccess) {
            FileAccessType.NONE -> throw notConfigured(server)
            FileAccessType.LOCAL -> LocalFileAccess(path, symlinks)
            FileAccessType.SSH -> SshFileAccess(ssh, connections.ssh(server) ?: throw notConfigured(server), path, symlinks)
        }
    }

    /** Where the folder is, as text; changes when host, port, user or path change. */
    fun location(server: GameServer, root: ServerRoot): String {
        val path = root.path(server).orEmpty()
        val ssh = connections.ssh(server)
        return if (server.fileAccess == FileAccessType.SSH && ssh != null) "ssh://${ssh.user}@${ssh.host}:${ssh.port}$path" else "local:$path"
    }

    private fun notConfigured(server: GameServer) =
        FileAccessException("No file access set up for ${server.name}.", UiMessage("files.error.not-set-up", server.name))
}
