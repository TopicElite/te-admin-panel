package de.topicelite.admin_panel.models.fiveMDatabase

/**
 * Result of a phone number change or phone removal (see `services/fivem/FiveMPhoneNumberService`).
 *
 * The controller translates `message` and passes it to the UI as a flash attribute; the full details
 * (table list, errors) are in the server log and the `UserNote`.
 */
data class PhoneChangeResult(
    val success: Boolean,
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val oldNumber: String? = null,
    val newNumber: String? = null,
    val affectedRows: Int = 0,
    val tables: Set<String> = emptySet(),
    val backupFileName: String? = null,
)
