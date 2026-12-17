package de.topicelite.admin_panel.enums

/**
 * Area of a pending removal ([de.topicelite.admin_panel.entities.PendingRemoval]); each matches one
 * "publish" button (and thus one deploy request).
 */
enum class RemovalScope(val displayName: String) {
    ITEM("Item"),
    SHOP("Shop"),
    SELL_SHOP("Ankauf-Shop"),
    CRAFTING("Crafting"),
    GARAGE("Garage"),
    ;

    companion object {
        /** Everything "generate on dev" in the inventory panel writes in one go. */
        val INVENTORY = setOf(ITEM, SHOP, SELL_SHOP, CRAFTING)
    }
}
