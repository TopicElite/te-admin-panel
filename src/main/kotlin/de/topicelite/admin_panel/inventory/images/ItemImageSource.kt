package de.topicelite.admin_panel.inventory.images

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.settings.ItemImageSettings

/** Where the item images are (setting `item-images.source`); short name `item-images.source.<id>`. */
enum class ItemImageSource(val id: String) : Translatable {
    /** `<panel.data-dir>/items`, served at `/item-images`; in the game via `inventory:imagepath`. */
    PANEL(ItemImageSettings.PANEL),

    /** Any web server below a base address; uploads only with a write path. */
    WEB(ItemImageSettings.WEB),

    /** `web/images` of ox_inventory on a game server, read and written through its file access. */
    OX_INVENTORY(ItemImageSettings.OX_INVENTORY);

    override val labelKey: String get() = "item-images.source.$id"

    companion object {
        fun of(id: String): ItemImageSource = entries.firstOrNull { it.id == id } ?: PANEL
    }
}

/**
 * File names of item images. ox_inventory looks up `<item>.png` and keeps the case of the item name:
 * normal items are lower case, weapons upper case (`WEAPON_PISTOL.png`), so upper case stays allowed.
 * No separators, no leading dot: the name always ends up directly in the image folder.
 */
object ItemImageNames {
    private val FILE = Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,127}\\.(?i:png|webp|jpe?g|gif)")
    private val ITEM = Regex("[A-Za-z0-9_-]{1,100}")

    fun isFile(name: String): Boolean = FILE.matches(name)

    /** `<item>.png`, or `null` if the item name cannot be a file name (an item has to be renamed first). */
    fun pngOf(itemName: String): String? = if (ITEM.matches(itemName)) "$itemName.png" else null
}

/** A folder on a game server: [path] below [root] of [server]. */
data class ServerFolder(val server: GameServer, val root: ServerRoot, val path: String) {
    /** Changes when server or folder change; separates the cached images of different folders. */
    val cacheScope: String get() = "${server.key}|${root.name}|$path"

    fun file(fileName: String): String = "$path/$fileName"

    /**
     * `nui://<resource>/<rest>/` of a folder below `resources/`: category folders in brackets (`[ox]`) are
     * no part of the resource name. `null` when the folder names no resource.
     */
    fun nuiBase(): String? = nuiBase(path)

    companion object {
        fun nuiBase(resourcesRelative: String): String? {
            val segments = runCatching { RelativePath.parse(resourcesRelative).segments }.getOrNull() ?: return null
            val inResource = segments.dropWhile { it.startsWith("[") && it.endsWith("]") }
            if (inResource.isEmpty()) return null
            return "nui://" + inResource.joinToString("/") + "/"
        }
    }
}
