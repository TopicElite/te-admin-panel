package de.topicelite.admin_panel.configchannel

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/**
 * A block of a resource without a panel module (e.g. the HUD presets of te_hud), found in the config tables of a game
 * database. The panel knows nothing about its content, so it is edited as plain JSON and the working state is what
 * the editor sends ([draft]); the resource checks every value itself.
 *
 * No subject right exists for such a block: whoever may transfer deploy requests to some kind of server may edit
 * it, and publishing still needs the transfer right of the target's kind ([ConfigPublicationService.mayPublish]).
 * There is no file route: the resource decides itself whether it reads the channel.
 */
class GenericConfigBlock(
    override val resource: String,
    override val name: String,
    private val data: String = "{}",
) : ConfigBlock {
    override val labelKey = "config.generic.label"
    override val supportsFile = false

    override fun mayEdit(user: WebUser): Boolean = mayEditAny(user)

    override fun draft(): String = data

    /** The same block with the JSON of the editor as working state. */
    fun withDraft(json: String?): GenericConfigBlock = GenericConfigBlock(resource, name, json ?: "{}")

    companion object {
        /** Lower than the channel's 4 MB: the editor posts the text as a form field. */
        const val MAX_EDIT_BYTES = 1024 * 1024

        private val mapper = jacksonObjectMapper()

        fun mayEditAny(user: WebUser): Boolean = user.administrator ||
            user.permissions.canTransferDeployRequestsTest || user.permissions.canTransferDeployRequestsLive

        /** Why [json] cannot be published, `null` when it is a JSON object or list within [MAX_EDIT_BYTES]. */
        fun problem(json: String): UiMessage? {
            if (json.toByteArray(Charsets.UTF_8).size > MAX_EDIT_BYTES) return UiMessage("config.generic.error.too-large", (MAX_EDIT_BYTES / 1024).toString())
            val tree = runCatching { mapper.readTree(json) }.getOrNull() ?: return UiMessage("config.generic.error.invalid-json")
            return if (tree.isObject || tree.isArray) null else UiMessage("config.generic.error.invalid-json")
        }

        /** [json] indented for the editor; unparsable text comes back unchanged. */
        fun pretty(json: String?): String {
            if (json.isNullOrBlank()) return "{}"
            return runCatching { mapper.writerWithDefaultPrettyPrinter().writeValueAsString(mapper.readTree(json)) }.getOrDefault(json)
        }
    }
}

/**
 * What a server's game database says about its generic blocks. [missingTables] = tables of the channel the database
 * lacks (all of [ConfigChannelStore.TABLES]); [unreachable] = the database could not be read. Either one explains an
 * empty [blocks], so the page shows it instead of claiming no resource uses the channel.
 */
data class GenericBlockScan(
    val blocks: List<GenericConfigBlock> = emptyList(),
    val missingTables: List<String> = emptyList(),
    val unreachable: Boolean = false,
)

/**
 * Finds the generic blocks of a server: every (resource, name) in its config tables that no [ConfigBlock] bean
 * registers — also not one of a module that is off, its block must not turn up as raw JSON.
 */
@Component
class GenericConfigBlocks(private val blocks: ConfigBlocks, private val databases: GameDatabases) {
    fun on(server: GameServer?): List<GenericConfigBlock> = scan(server).blocks

    fun scan(server: GameServer?): GenericBlockScan {
        val db = server?.let(databases::of) ?: return GenericBlockScan()
        val registered = blocks.all.map { it.key }.toSet()
        val read = db.inTransaction { conn ->
            val missing = ConfigChannelStore.missingTables(conn)
            // The mailbox is only needed to write; the list of blocks needs the three config tables.
            val found = if (missing.any { it in ConfigChannelStore.CONFIG_TABLES }) emptyList() else ConfigChannelStore.blocks(conn)
            found to missing
        } ?: return GenericBlockScan(unreachable = true)
        val (found, missing) = read
        val list = found
            .filter { (resource, name) -> ConfigBlock.validName(resource) && ConfigBlock.validName(name) }
            .map { (resource, name) -> GenericConfigBlock(resource, name) }
            .filter { it.key !in registered }
            .sortedBy { it.key }
        return GenericBlockScan(list, missing)
    }

    fun visibleTo(user: WebUser, server: GameServer?): GenericBlockScan =
        if (GenericConfigBlock.mayEditAny(user)) scan(server) else GenericBlockScan()

    /** The block [key] when it exists on one of [servers] and [user] may edit it. */
    fun find(user: WebUser, key: String, vararg servers: GameServer?): GenericConfigBlock? {
        if (!GenericConfigBlock.mayEditAny(user)) return null
        return servers.filterNotNull().distinctBy { it.id }.firstNotNullOfOrNull { server -> on(server).firstOrNull { it.key == key } }
    }
}
