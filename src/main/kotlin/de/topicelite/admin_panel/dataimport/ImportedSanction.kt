package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.entities.User
import java.time.LocalDateTime

/** A sanction the import takes over; the services create it without Discord message or kick. */
data class ImportedSanction(
    val affected: User,
    val from: User,
    val reason: String,
    val at: LocalDateTime,
    val revocation: ImportedRevocation? = null,
)

/** The sanction was already lifted in the source. */
data class ImportedRevocation(val at: LocalDateTime?, val by: User, val reason: String)
