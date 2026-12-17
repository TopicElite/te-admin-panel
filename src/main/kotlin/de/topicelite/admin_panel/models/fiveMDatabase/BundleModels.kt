package de.topicelite.admin_panel.models.fiveMDatabase

/** An item in the "grant bundle" selection (source: `ItemDefinition`, without `te_bundle`). */
data class BundleItemOption(
    val name: String,
    val label: String,
    /** Weight per piece in grams; only for showing the total in the modal. */
    val weight: Int,
)

/** Result of a bundle grant. The controller translates [message] and passes it to the UI as a flash attribute. */
data class BundleGrantResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
)
