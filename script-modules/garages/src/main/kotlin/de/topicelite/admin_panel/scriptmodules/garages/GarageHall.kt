package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Walk-in interior of a public or job garage (`hall` in `te_garage/config/garages.lua`). Mirrors the keys
 * of `Config.Halls.types` in `te_garage/config/config.default.lua` that set `use.public` or `use.job`;
 * [kinds] is exactly that `use`. House-only halls (`use.house`) are missing, `te_housing` assigns them.
 *
 * Only used for the selection list and validation on save. [luaValue] is stored as **text** in
 * `GarageDefinition.hallKey`, not this enum: a new hall type in te_garage only needs a new constant here,
 * with no column constraint to migrate first. A key that is unknown here or no longer allowed for the
 * kind stays on the record and is still written out; te_garage decides whether it knows and allows it.
 */
enum class GarageHall(val luaValue: String, val kinds: Set<GarageKind>) : Translatable {
    GARAGE10("garage10", setOf(GarageKind.PUBLIC)),
    OFFICE_MAZE("office_maze", setOf(GarageKind.PUBLIC, GarageKind.JOB)),
    ECLIPSE("eclipse", setOf(GarageKind.JOB)),
    CARTEL("cartel", setOf(GarageKind.JOB)),
    WAREHOUSE_CE("warehouse_ce", setOf(GarageKind.JOB)),
    TUNER("tuner", setOf(GarageKind.JOB)),
    ;

    override val labelKey: String get() = "garages.hall.${luaValue.replace('_', '-')}"

    fun allows(kind: GarageKind): Boolean = kind in kinds

    val kindsAttr: String get() = kinds.joinToString(" ") { it.name }

    companion object {
        fun fromLua(value: String?): GarageHall? =
            entries.firstOrNull { it.luaValue == value?.trim() }

        fun forKind(kind: GarageKind): List<GarageHall> = entries.filter { it.allows(kind) }

        fun isAllowed(key: String?, kind: GarageKind): Boolean = fromLua(key)?.allows(kind) == true
    }
}
