package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.modules.ModuleService
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component

/**
 * One block of settings a resource takes over the config channel of te_bridge (`te_bridge/sql/config.sql`). A script
 * module registers its blocks as beans; the core never names them.
 *
 * [resource] and [name] are the keys in the game database and in the events of te_bridge (letters, digits, `_`, `-`,
 * `.`, at most 64 characters). [draft] is the panel's working state as JSON; what a test server gets. The resource
 * checks every value again and keeps its last valid revision when it refuses one.
 */
interface ConfigBlock {
    val resource: String
    val name: String

    /** Message key of the block's name on the page. */
    val labelKey: String

    /** Key of the panel module the block belongs to; while it is off the block is hidden. `null` = always shown. */
    val module: String? get() = null

    /** `false`: the resource reads only the database, the file route cannot be picked. */
    val supportsFile: Boolean get() = true

    /** The subject right of the block (e.g. managing garages). Publishing needs the transfer right on top. */
    fun mayEdit(user: WebUser): Boolean

    /** The working state of the panel as JSON object or list. */
    fun draft(): String

    val key: String get() = keyOf(resource, name)

    companion object {
        private val NAME = Regex("^[A-Za-z0-9_.-]{1,64}$")

        fun validName(value: String): Boolean = NAME.matches(value)

        fun keyOf(resource: String, name: String) = "$resource/$name"
    }
}

/**
 * All registered blocks; invalid names fail the start, a block must not reach the game database with them. Without
 * any script module that registers one the list is empty.
 */
@Component
class ConfigBlocks(blocks: ObjectProvider<ConfigBlock>, private val modules: ModuleService) {
    val all: List<ConfigBlock> = blocks.orderedStream().toList().sortedBy { it.key }

    init {
        all.forEach { require(ConfigBlock.validName(it.resource) && ConfigBlock.validName(it.name)) { "Invalid config block ${it.key}" } }
        require(all.map { it.key }.toSet().size == all.size) { "Config block registered twice" }
    }

    fun find(key: String?): ConfigBlock? = key?.let { k -> active().firstOrNull { it.key == k } }

    /** Blocks of modules that are on. */
    fun active(): List<ConfigBlock> = all.filter { block -> block.module?.let(modules::isEnabled) ?: true }

    fun visibleTo(user: WebUser): List<ConfigBlock> = active().filter { user.administrator || it.mayEdit(user) }
}
