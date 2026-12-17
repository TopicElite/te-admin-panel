package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.enums.ConsumeType

/**
 * Defaults for consumable items (esx_basicneeds), the single source for them.
 *
 * Two consumers that must not drift apart:
 *  - `LuaGeneratorService` writes [ConsumePreset.animLines] for items without an anim override.
 *  - `inventory/items.html` gets the values as data attributes and prefills empty fields when "consumable" is
 *    enabled or the type changes (`static/js/item-editor.js`).
 *
 * Status and clip are the most common values of the imported items: food 650000 with
 * `mp_player_int_eat_burger_fp`, drink 600000 with `loop_bottle`. The clip is the `_fp` variant on purpose so a
 * new item moves like the existing ones. The props are vanilla models so the prefill shows without a streaming
 * resource.
 *
 * ⚠️ Format contract with esx_basicneeds: `anim.name` (never `clip`), `settings` is required.
 */
object ConsumeDefaults {

    data class ConsumePreset(
        val status: Int,
        val prop: String,
        val remove: Boolean,
        val animLines: List<String>,
    ) {
        /** Exactly the format the imported items carry in their `consumeAnimOverride`. */
        val animLua: String get() = animLines.joinToString("\n")
    }

    val food = ConsumePreset(
        status = 650000,
        prop = "prop_cs_burger_01",
        remove = true,
        animLines = listOf(
            "anim = {",
            "\tdict = 'mp_player_inteat@burger',",
            "\tname = 'mp_player_int_eat_burger_fp',",
            "\tsettings = { 8, -8, -1, 49, 0, 0, 0, 0 },",
            "},",
            "pos = vec3(0.12, 0.028, 0.001),",
            "rot = vec3(10.0, 175.0, 0.0),",
        ),
    )

    val drink = ConsumePreset(
        status = 600000,
        prop = "v_res_mcofcup",
        remove = true,
        animLines = listOf(
            "anim = {",
            "\tdict = 'mp_player_intdrink',",
            "\tname = 'loop_bottle',",
            "\tsettings = { 8, -8, -1, 49, 0, 0, 0, 0 },",
            "},",
            "pos = vec3(0.12, 0.028, 0.001),",
            "rot = vec3(10.0, 175.0, 0.0),",
        ),
    )

    fun of(type: ConsumeType?): ConsumePreset = if (type == ConsumeType.DRINK) drink else food
}
