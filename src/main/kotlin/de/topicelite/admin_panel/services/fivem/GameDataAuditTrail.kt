package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.springframework.stereotype.Component

/**
 * The record of a change to a character in the game database (phone number, deletion, bundle, phone apps, any
 * other change) or a vehicle (plate change) when the player has no panel user to put the note on: the note goes to
 * `panel_audit_log` ([AuditKind.GAME_DATA], subject `character:<key>` or `vehicle:<plate>`, the note as the new value)
 * instead of a text log, which must not carry character keys, numbers, plates or names in full (`LogRedaction`).
 */
@Component
class GameDataAuditTrail(private val repository: PanelAuditEntryRepository) {

    fun noteWithoutUser(characterKey: String, note: String, fromUser: User) = record(subject(characterKey), note, fromUser)

    fun vehicleNoteWithoutUser(plate: String, note: String, fromUser: User) =
        record((VEHICLE_PREFIX + plate).take(128), note, fromUser)

    private fun record(subject: String, note: String, fromUser: User) {
        repository.save(
            PanelAuditEntry(
                kind = AuditKind.GAME_DATA,
                subject = subject,
                newValue = note,
                changedBy = AuditActor.of(fromUser),
            ),
        )
    }

    companion object {
        const val SUBJECT_PREFIX = "character:"
        const val VEHICLE_PREFIX = "vehicle:"

        fun subject(characterKey: String) = (SUBJECT_PREFIX + characterKey).take(128)
    }
}
