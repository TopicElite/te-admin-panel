package de.topicelite.admin_panel.models.fiveMDatabase

/** Vehicle with the placeholder owner `stash:<licenseHash>` (kept when a character is deleted). */
data class StashedVehicle(
    val plate: String,
    val spawnname: String?,
    /** Stored model hash without a known name; the page shows „Hash …“. */
    val modelHash: Long? = null,
)

/** Result of a character deletion; the controller translates [message]. */
data class CharDeleteResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val deletedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val failedTables: List<String> = emptyList(),
    val stashedPlates: List<String> = emptyList(),
    val backupFileName: String? = null,
)
