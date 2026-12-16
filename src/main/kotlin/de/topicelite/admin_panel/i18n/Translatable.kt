package de.topicelite.admin_panel.i18n

/**
 * A value whose name on screen is the message [labelKey] (template: `th:text="#{${x.labelKey}}"`).
 * Enums that show up in the interface implement it instead of carrying a German or English label;
 * `MessageBundleTest` finds every such enum and checks that each constant's key exists in all languages.
 */
interface Translatable {
    val labelKey: String
}
