package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.FileMissingException
import de.topicelite.admin_panel.gameserver.files.FileType
import de.topicelite.admin_panel.gameserver.files.SymlinkPolicy
import de.topicelite.admin_panel.gameserver.files.UnsafePathException
import de.topicelite.admin_panel.gameserver.files.WriteMode
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component
import java.io.IOException

/**
 * Reads and writes the `.cfg` files of a server: `server.cfg` and `configs/<name>.cfg` in its data
 * folder, nothing else, and never through a symlink.
 *
 * A new file takes owner and mode from `server.cfg`: whoever protects that one (license key) protects
 * the others with it.
 */
@Component
class TxAdminConfigFileStore(private val files: GameServerFiles) {

    data class ConfigFileInfo(val path: String, val size: Long, val modifiedEpochSec: Long)

    /** [ui] for the page, the message (German) for logs and the protocol. */
    class StoreException(val ui: UiMessage, message: String) : RuntimeException(message)

    /** Can the panel reach the config files of this server at all? Without trying. */
    fun available(server: GameServer): Boolean = files.isAvailable(server, ServerRoot.DATA)

    fun list(server: GameServer): List<ConfigFileInfo> = access(server) { data ->
        val inData = data.list().filter { it.name == SERVER_CFG || it.name == CONFIG_DIR }
        val main = inData.filter { it.name == SERVER_CFG && it.type == FileType.FILE }
            .map { ConfigFileInfo(SERVER_CFG, it.size, it.modifiedEpochSec) }
        val hasFolder = inData.any { it.name == CONFIG_DIR && it.type == FileType.DIRECTORY }
        val others = if (!hasFolder) emptyList() else data.list(CONFIG_DIR)
            .filter { it.type == FileType.FILE && NAME_PATTERN.matches(it.name) }
            .map { ConfigFileInfo("$CONFIG_DIR/${it.name}", it.size, it.modifiedEpochSec) }
        main + others.sortedBy { it.path }
    }

    /** `null` when the file does not exist. */
    fun read(server: GameServer, path: String): ByteArray? = access(server, path) { data ->
        try {
            data.read(path, MAX_BYTES)
        } catch (_: FileMissingException) {
            null
        }
    }

    fun write(server: GameServer, path: String, content: ByteArray) {
        requireSize(content)
        access(server, path) { it.write(path, content, WriteMode.REPLACE) }
    }

    fun create(server: GameServer, path: String, content: ByteArray) {
        requireSize(content)
        access(server, path) { it.write(path, content, WriteMode.CREATE, permissionsLike = SERVER_CFG) }
    }

    private fun requireSize(content: ByteArray) {
        if (content.size > MAX_BYTES) throw StoreException(UiMessage("txadmin.config.too-large", MAX_BYTES / 1024), "Datei zu groß (max. ${MAX_BYTES / 1024} KB).")
    }

    private fun <T> access(server: GameServer, path: String = SERVER_CFG, action: (FileAccess) -> T): T {
        if (!isAllowedPath(path)) throw StoreException(UiMessage("txadmin.config.path-not-allowed", path), "Pfad nicht erlaubt: $path")
        return try {
            action(files.open(server, ServerRoot.DATA, SymlinkPolicy.FORBIDDEN))
        } catch (e: FileAccessException) {
            throw StoreException(e.ui ?: e.message?.let { UiMessage("txadmin.text", it) } ?: UiMessage("txadmin.config.access-failed"), e.message ?: "Zugriff fehlgeschlagen.")
        } catch (e: UnsafePathException) {
            throw StoreException(e.message?.let { UiMessage("txadmin.text", it) } ?: UiMessage("txadmin.config.path-not-allowed", path), e.message ?: "Pfad nicht erlaubt: $path")
        } catch (e: IOException) {
            throw StoreException(UiMessage("txadmin.config.access-failed-on", path, e.message ?: ""), "Zugriff auf $path fehlgeschlagen: ${e.message}")
        }
    }

    companion object {
        const val SERVER_CFG = "server.cfg"
        const val CONFIG_DIR = "configs"

        /** Allowed file name below `configs/`. */
        val NAME_PATTERN = Regex("^[a-z0-9][a-z0-9_-]{0,39}\\.cfg$")
        const val MAX_BYTES = 512 * 1024

        fun isAllowedPath(path: String): Boolean =
            path == SERVER_CFG ||
                (path.startsWith("$CONFIG_DIR/") && NAME_PATTERN.matches(path.removePrefix("$CONFIG_DIR/")))

        fun sha256(bytes: ByteArray): String = FileAccess.sha256(bytes)
    }
}
