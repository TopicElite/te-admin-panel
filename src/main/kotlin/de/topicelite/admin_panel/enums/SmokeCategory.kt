package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Which of the four tables of `devcore_smoke/configs` an item belongs to.
 * `null` on the item = not smokable. An item is in exactly one table.
 */
enum class SmokeCategory(override val labelKey: String, val luaTable: String) : Translatable {
    /** Cigarette, joint, cigar, bong, vape; the kind is in `smokeType`. */
    SMOKING_ITEM("inventory.smoke-category.smoking-item", "SmokingItems"),
    CIGARETTE_PACK("inventory.smoke-category.cigarette-pack", "CigarettePack"),
    LIGHTER("inventory.smoke-category.lighter", "Lighters"),
    ROLLING_PAPER("inventory.smoke-category.rolling-paper", "RollingPapers"),
}
