package de.topicelite.admin_panel.models.fiveMDatabase

/** Ein Item in der Auswahl „Bundle vergeben" (Quelle: `ItemDefinition`, ohne `te_bundle`). */
data class BundleItemOption(
    val name: String,
    val label: String,
    /** Stückgewicht in Gramm — nur zur Anzeige der Summe im Modal. */
    val weight: Int,
)

/** Ergebnis einer Bundle-Vergabe. [message] übersetzt der Controller und gibt sie als Flash-Attribut in die UI. */
data class BundleGrantResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
)
