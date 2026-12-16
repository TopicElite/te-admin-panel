package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.inventory.ResourceLoadCheck
import org.springframework.stereotype.Service

/**
 * Writes generated Lua files into `resources/` of the workshop server ([ServerRole.WORKSHOP]). From there
 * they travel through a deploy request.
 */
@Service
class LuaFileWriteService(
    private val roles: GameServerRoles,
    private val files: GameServerFiles,
) {
    /** Server the files are written to, `null` when none is set up. */
    fun target(): GameServer? = roles.server(ServerRole.WORKSHOP)?.takeIf { files.isAvailable(it, ServerRoot.RESOURCES) }

    fun write(server: GameServer, relativePath: String, content: String) {
        files.open(server, ServerRoot.RESOURCES).write(relativePath, content.toByteArray(Charsets.UTF_8))
    }

    /** Whether the resource of [relativePath] exists on [server] and loads the file ([ResourceLoadCheck]). */
    fun loadCheck(server: GameServer, relativePath: String): ResourceLoadCheck.Result {
        val access = files.open(server, ServerRoot.RESOURCES)
        return ResourceLoadCheck.check(relativePath) { path -> access.textOrNull(path) }
    }

    private fun FileAccess.textOrNull(path: String): String? = try {
        if (exists(path)) String(read(path), Charsets.UTF_8) else null
    } catch (e: FileAccessException) {
        null
    }

    companion object {
        const val NO_TARGET = "Kein Arbeitsserver mit Dateizugriff eingerichtet (Einstellungen → Server)."
    }
}
