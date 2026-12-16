package de.topicelite.admin_panel.configs

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * Defaults of the generated inventory files (file route), relative to the resources folder of a server
 * (`GameServer.resourcesPath`). Each server can set its own path under Settings → Servers → (server) → Open inventory
 * (`inventory/ItemFilePaths`, table `item_file_setting`); these values only apply where none is saved. Where te_bridge
 * reports the folder of ox_inventory, the part up to `ox_inventory` follows it (`inventory/ResourceFolders`).
 * Buyback shops and crafting have no standard script, so they have no default: without a path nothing is written.
 * Item images and the files of the item extensions are set per server as well (`inventory/images`, `inventory/extensions`).
 */
@Component
class ItemManagementConfig {

    /**
     * Item file of the file route: an own file next to `data/items.lua`, loaded by the stub of te_bridge
     * (docs/items.md). The panel never overwrites `data/items.lua`, which people keep by hand.
     */
    @Value("\${config.items.ox-items-relative-path:[ox]/ox_inventory/data/te_panel_items.lua}")
    var oxItemsRelativePath: String = "[ox]/ox_inventory/data/te_panel_items.lua"

    @Value("\${config.items.shops-relative-path:[ox]/ox_inventory/data/shops.lua}")
    var shopsRelativePath: String = "[ox]/ox_inventory/data/shops.lua"

    /** Buyback shops (`Config.Shops`, see `ShopLuaGenerator`); empty = no default. */
    @Value("\${config.items.sellitems-relative-path:}")
    var sellitemsRelativePath: String = ""

    /** Crafting (`Config.Categories/Recipes/Workbenches`, see `ShopLuaGenerator`); empty = no default. */
    @Value("\${config.items.crafting-relative-path:}")
    var craftingRelativePath: String = ""
}
