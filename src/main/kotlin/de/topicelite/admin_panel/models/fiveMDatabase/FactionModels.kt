package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/**
 * A character from the FiveM game DB as the faction member list needs it.
 *
 * Deliberately not [CharacterListItem]: it lacks `jobGrade` and `gradeLabel`, which are the actual
 * information for the ranking within a faction.
 */
data class FactionJobMember(
    /** `users.identifier`, format `char{n}:{hash}`. */
    val identifier: String,
    /** Hash without the `char{n}:` prefix; part of the character detail URL. */
    val licenseHash: String,
    val charNum: Int,
    val firstName: String,
    val lastName: String,
    val job: String,
    val jobLabel: String,
    val jobGrade: Int,
    /** Grade label from `job_grades`; `null` if the grade is not set up there. */
    val gradeLabel: String?,
    val lastSeen: LocalDateTime?,
    /** Downed according to the ambulance script (open row in `ems_deaths`), see [EmsDeathStage]. */
    val isDead: Boolean,
    /** Downed stage, `null` = standing. */
    val deathStage: String? = null,
    /**
     * Employment suspended (field `employment.suspended`): the character cannot go on duty with this
     * job. Read-only in the panel; only the multijob script sets it.
     */
    val suspended: Boolean = false,
    /**
     * The membership comes from an employment (entity `employment`), not only from the character's
     * active job.
     *
     * Currently not shown (second-job members are listed as equals). The field falls out of the merge
     * anyway and saves a second query should the distinction be wanted later.
     */
    val fromMultiJob: Boolean = false,
) {
    val fullName: String get() = "$firstName $lastName".trim()
    val characterPath: String? get() = CharacterLinks.view(identifier)
}
