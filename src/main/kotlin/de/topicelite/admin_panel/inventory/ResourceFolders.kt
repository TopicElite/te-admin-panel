package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerRepository
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionDetection
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Where a resource lies on a server, relative to its resources folder (`[ox]/ox_inventory`), as te_bridge reports
 * it (`resources.paths`, from `GetResourcePath`). `null` = not reported (no game database, older bridge, resource
 * not installed). The default paths of the generated files follow it ([ItemFilePaths]).
 */
interface ResourceFolders {
    fun folderOf(server: GameServer, resource: String): String?

    /** The reported folders of [resource] on every server, to recognise the default paths of all of them. */
    fun allFoldersOf(resource: String): Set<String>

    companion object {
        /** Nothing reported anywhere: the configured defaults apply. */
        val NONE = object : ResourceFolders {
            override fun folderOf(server: GameServer, resource: String): String? = null
            override fun allFoldersOf(resource: String): Set<String> = emptySet()
        }

        private val FOLDER = Regex("[A-Za-z0-9_\\-\\[\\]. /]+")

        /** A reported folder the panel accepts as part of a path: relative, inside the resources folder. */
        fun safeFolder(folder: String?): String? {
            val f = folder?.trim()?.trim('/')?.takeIf { it.isNotBlank() } ?: return null
            if (!f.matches(FOLDER) || f.split('/').any { it == ".." || it == "." || it.isBlank() }) return null
            return f
        }
    }
}

/** [ResourceFolders] from the report of te_bridge, read from the game database at most every [MAX_AGE] per server. */
@Component
class ReportedResourceFolders(
    private val detection: ItemExtensionDetection,
    private val servers: GameServerRepository,
) : ResourceFolders {
    private data class Cached(val at: Instant, val folders: Map<String, String>)

    private val cache = ConcurrentHashMap<Long, Cached>()

    override fun folderOf(server: GameServer, resource: String): String? =
        folders(server)[resource]?.let(ResourceFolders::safeFolder)

    override fun allFoldersOf(resource: String): Set<String> =
        servers.findAll().mapNotNull { folderOf(it, resource) }.toSet()

    private fun folders(server: GameServer): Map<String, String> {
        val id = server.id ?: return emptyMap()
        val now = Instant.now()
        val cached = cache[id]
        cached?.takeIf { it.at.isAfter(now - MAX_AGE) }?.let { return it.folders }
        val folders = try {
            detection.read(server)?.paths.orEmpty()
        } catch (e: Exception) {
            // a game database that is down for a moment keeps the last report
            logger.debug("Resource folders of {} not readable: {}", server.key, e.message)
            cached?.folders.orEmpty()
        }
        cache[id] = Cached(now, folders)
        return folders
    }

    private companion object {
        val MAX_AGE: Duration = Duration.ofSeconds(30)
        val logger = LoggerFactory.getLogger(ReportedResourceFolders::class.java)
    }
}
