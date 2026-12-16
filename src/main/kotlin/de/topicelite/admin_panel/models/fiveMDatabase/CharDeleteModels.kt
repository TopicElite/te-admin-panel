package de.topicelite.admin_panel.models.fiveMDatabase

/** Fahrzeug mit Platzhalter-Owner `stash:<licenseHash>` (bei Charakter-Löschung aufbewahrt). */
data class StashedVehicle(
    val plate: String,
    val spawnname: String?,
    /** Stored model hash without a known name; the page shows „Hash …“. */
    val modelHash: Long? = null,
)

/** Ergebnis einer Charakter-Löschung; [message] übersetzt der Controller. */
data class CharDeleteResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val deletedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val failedTables: List<String> = emptyList(),
    val stashedPlates: List<String> = emptyList(),
    val backupFileName: String? = null,
)
