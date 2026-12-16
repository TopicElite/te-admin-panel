package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * In welche der vier Tabellen von `devcore_smoke/configs` ein Item gehört.
 * `null` am Item = nicht rauchbar. Ein Item steht in genau einer Tabelle.
 */
enum class SmokeCategory(override val labelKey: String, val luaTable: String) : Translatable {
    /** Zigarette, Joint, Zigarre, Bong, Vape — Art steht in `smokeType`. */
    SMOKING_ITEM("inventory.smoke-category.smoking-item", "SmokingItems"),
    CIGARETTE_PACK("inventory.smoke-category.cigarette-pack", "CigarettePack"),
    LIGHTER("inventory.smoke-category.lighter", "Lighters"),
    ROLLING_PAPER("inventory.smoke-category.rolling-paper", "RollingPapers"),
}
