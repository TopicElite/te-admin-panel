package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Kind of a garage (`kind` in `te_garage/config/garages.lua`).
 *
 * Only the kinds that can appear in the config. `house` and `custody` are missing on purpose: another
 * resource registers them at runtime (`RegisterGarage`, e.g. `te_housing`), they come and go with the
 * houses, and only the registering script knows who may open them. Hard-wiring a house garage from the
 * panel would let it outlive a house that was sold long ago.
 */
enum class GarageKind(val luaValue: String, val color: String) : Translatable {
    PUBLIC("public", "#34d399"),
    JOB("job", "#60a5fa"),
    IMPOUND("impound", "#f59e0b"),
    ;

    override val labelKey: String get() = "garages.kind.$luaValue"

    companion object {
        fun fromLua(value: String?): GarageKind =
            entries.firstOrNull { it.luaValue.equals(value?.trim(), ignoreCase = true) } ?: PUBLIC
    }
}
