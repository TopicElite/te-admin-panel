package de.topicelite.admin_panel.inventory.extensions

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.services.fivem.LuaGeneratorService
import org.springframework.stereotype.Component

/** A part of the item editor. Several extensions may fill one part (consumption: ox_inventory or esx_basicneeds). */
enum class ItemEditorSection {
    /** consumable, type, status, prop, remove */
    CONSUME,
    /** the animation override of esx_basicneeds */
    CONSUME_ANIM,
    ALCOHOL,
    SMOKE,
}

/** Where the values of an extension go. */
sealed interface ItemExtensionTarget {
    /** Into the item definition itself: `te_items` via te_bridge (database route) or the item file (file route). */
    data object Item : ItemExtensionTarget

    /** An own file of the extension's resource; the path is set per server, the file route's load check applies. */
    data class File(val defaultPath: String) : ItemExtensionTarget
}

/**
 * An optional script an item can carry values for (docs/items.md → "Extensions"). Each server switches its
 * extensions on or off ([ItemExtensionSettings]); the editor only shows the parts of switched-on extensions,
 * generating skips switched-off ones and says so. New extensions are further beans of this type.
 */
interface ItemExtension {
    /** Stable key, stored per server. */
    val key: String
    /** The resource that has to run on the server (te_bridge reports its state). */
    val resource: String
    val sections: Set<ItemEditorSection>
    val target: ItemExtensionTarget
    /** On for a server nobody configured yet. */
    val enabledByDefault: Boolean
    /** Keys of extensions that must not be on together with this one. */
    val conflicts: Set<String> get() = emptySet()
    val order: Int
    val labelKey: String get() = "item-extension.$key"
    val hintKey: String get() = "item-extension.$key.hint"

    /** Whether [item] carries values for this extension. */
    fun uses(item: ItemDefinition): Boolean

    /** Content of the own file ([ItemExtensionTarget.File] only). */
    fun generate(generator: LuaGeneratorService, items: List<ItemDefinition>, includeDrafts: Boolean): String? = null

    val defaultPath: String? get() = (target as? ItemExtensionTarget.File)?.defaultPath
}

/** Consumption through ox_inventory itself (`client.status`, `anim`, `prop`, `usetime`); needs no further script. */
@Component
class OxConsumeExtension : ItemExtension {
    override val key = KEY
    override val resource = "ox_inventory"
    override val sections = setOf(ItemEditorSection.CONSUME)
    override val target = ItemExtensionTarget.Item
    override val enabledByDefault = true
    override val conflicts = setOf(BasicneedsExtension.KEY)
    override val order = 10
    override fun uses(item: ItemDefinition) = item.consumable

    companion object {
        const val KEY = "ox-consume"
    }
}

@Component
class BasicneedsExtension : ItemExtension {
    override val key = KEY
    override val resource = "esx_basicneeds"
    override val sections = setOf(ItemEditorSection.CONSUME, ItemEditorSection.CONSUME_ANIM)
    override val target = ItemExtensionTarget.File("[esx_addons]/esx_basicneeds/config_items.lua")
    override val enabledByDefault = false
    override val conflicts = setOf(OxConsumeExtension.KEY)
    override val order = 20
    override fun uses(item: ItemDefinition) = item.consumable
    override fun generate(generator: LuaGeneratorService, items: List<ItemDefinition>, includeDrafts: Boolean) =
        generator.generateBasicneeds(items, includeDrafts)

    companion object {
        const val KEY = "esx_basicneeds"
    }
}

@Component
class DevcoreNeedsExtension : ItemExtension {
    override val key = "devcore_needs"
    override val resource = "devcore_needs"
    override val sections = setOf(ItemEditorSection.ALCOHOL)
    override val target = ItemExtensionTarget.File("[standalone]/devcore_needs/configs/zzz_panel_consumeitems.lua")
    override val enabledByDefault = false
    override val order = 30
    override fun uses(item: ItemDefinition) = item.devcoreEnabled
    override fun generate(generator: LuaGeneratorService, items: List<ItemDefinition>, includeDrafts: Boolean) =
        generator.generateDevcore(items, includeDrafts)
}

/** devcore_smoke loads every Lua file under configs alphabetically: `zzz_` loads after `items.lua` and wins. */
@Component
class DevcoreSmokeExtension : ItemExtension {
    override val key = "devcore_smoke"
    override val resource = "devcore_smoke"
    override val sections = setOf(ItemEditorSection.SMOKE)
    override val target = ItemExtensionTarget.File("[standalone]/devcore_smoke/configs/zzz_panel_smokeitems.lua")
    override val enabledByDefault = false
    override val order = 40
    override fun uses(item: ItemDefinition) = item.smokeCategory != null
    override fun generate(generator: LuaGeneratorService, items: List<ItemDefinition>, includeDrafts: Boolean) =
        generator.generateSmoke(items, includeDrafts)
}

/** The register of all item extensions, in display order. */
@Component
class ItemExtensions(extensions: List<ItemExtension>) {
    val all: List<ItemExtension> = extensions.sortedBy { it.order }

    init {
        val duplicates = all.groupBy { it.key }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Item extensions with the same key: $duplicates" }
    }

    fun find(key: String): ItemExtension? = all.firstOrNull { it.key == key }

    val files: List<ItemExtension> get() = all.filter { it.target is ItemExtensionTarget.File }

    /** The resources te_bridge should report on: those of the extensions plus the inventory. */
    val watchedResources: List<String> get() = (all.map { it.resource } + "ox_inventory").distinct().sorted()
}
