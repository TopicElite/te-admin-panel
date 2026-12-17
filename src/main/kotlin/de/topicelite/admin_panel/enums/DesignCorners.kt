package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Corner style of the panel, chosen per WebUser.
 *
 * The lowercase enum name becomes `data-corners` on the `<html>` element and switches the
 * `--radius-*` tokens there. [SHARP] is the default (all radii 0).
 *
 * Round elements such as avatars keep a fixed `border-radius: 50%` and deliberately ignore this setting.
 */
enum class DesignCorners : Translatable {
    SHARP,
    ROUNDED,
    ;

    override val labelKey: String get() = "design.corners." + name.lowercase()
    val descriptionKey: String get() = "$labelKey.description"
}
