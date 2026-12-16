package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.enums.ConsumeType

/**
 * Standardwerte für konsumierbare Items (esx_basicneeds) — die EINE Stelle dafür.
 *
 * Zwei Abnehmer, die nicht auseinanderlaufen dürfen:
 *  - `LuaGeneratorService` schreibt [ConsumePreset.animLines] für Items ohne Anim-Override.
 *  - `inventory/items.html` bekommt die Werte als data-Attribute und belegt damit beim Aktivieren
 *    von „Konsumierbar" bzw. beim Typwechsel die leeren Felder vor (`static/js/item-editor.js`).
 *
 * Status und Clip entsprechen dem häufigsten Wert der importierten Bestands-Items
 * (einmaliger Bestandsimport): Essen 650000 mit `mp_player_int_eat_burger_fp`,
 * Trinken 600000 mit `loop_bottle`. Der Clip ist bewusst die `_fp`-Variante — alle 130 importierten
 * Burger-Items nutzen sie, ein neues Item soll sich genauso bewegen wie die bestehenden.
 * Die Props sind Vanilla-Modelle, damit die Vorbelegung ohne Streaming-Resource sichtbar ist.
 *
 * ⚠️ Format-Kontrakt mit esx_basicneeds: `anim.name` (nie `clip`), `settings` ist Pflicht.
 */
object ConsumeDefaults {

    data class ConsumePreset(
        val status: Int,
        val prop: String,
        val remove: Boolean,
        val animLines: List<String>,
    ) {
        /** Genau das Format, in dem die Import-Items ihren `consumeAnimOverride` tragen. */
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
