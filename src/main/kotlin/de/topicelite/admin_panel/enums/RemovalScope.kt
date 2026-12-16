package de.topicelite.admin_panel.enums

/**
 * Bereich einer gemerkten Löschung ([de.topicelite.admin_panel.entities.PendingRemoval]) —
 * entspricht je einem „Veröffentlichen"-Knopf (und damit einer Deploy-Anfrage).
 */
enum class RemovalScope(val displayName: String) {
    ITEM("Item"),
    SHOP("Shop"),
    SELL_SHOP("Ankauf-Shop"),
    CRAFTING("Crafting"),
    GARAGE("Garage"),
    ;

    companion object {
        /** Alles, was „Auf Dev generieren" im Inventar-Panel in einem Rutsch schreibt. */
        val INVENTORY = setOf(ITEM, SHOP, SELL_SHOP, CRAFTING)
    }
}
