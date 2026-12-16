package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.GameFeatureGap
import java.time.LocalDateTime

/**
 * One employment of a character — **one** job of a multijob script (entity `employment` of the schema mapping).
 *
 * **The data model in one sentence:** the employments are the list of jobs a character holds, the framework's job
 * of the character only marks **which** of them is active. A character has n rows here and exactly one of them with
 * [isActive] `= true` (or none, when the active job is no employment).
 *
 * Built only by [de.topicelite.admin_panel.services.fivem.CharacterJobService]. The optional values are `null` where
 * the server's mapping does not have them.
 */
data class MultiJobRow(
    /** The character key. */
    val identifier: String,
    val jobName: String,
    /** Label of the job — falls back to [jobName] when the job is not (or no longer) in the job list. */
    val jobLabel: String,
    val jobGrade: Int,
    /** Label of the grade — `null` when the grade is not set up. */
    val gradeLabel: String?,
    /** Total duty time in seconds, kept by the multijob script. */
    val totalSeconds: Long? = null,
    /** Number of finished shifts, kept by the multijob script. */
    val sessionCount: Int? = null,
    /** Hired at (UTC). */
    val createdAt: LocalDateTime? = null,
    /** Last time with this job (UTC). */
    val lastSeen: LocalDateTime? = null,
    /** Suspended: the character cannot go on duty with this job. */
    val suspended: Boolean = false,
    /** The framework's job of the character is this one. */
    val isActive: Boolean = false,
    /**
     * Only with [isActive]: the framework's grade differs from [jobGrade] of this employment.
     *
     * That is the drift that comes up when someone writes the character without the employment. Shown, but **not**
     * repaired by itself; changing data silently would be the worse outcome.
     */
    val activeGradeMismatch: Boolean = false,
) {
    /** Duty time in full hours, for the page; `null` when the script keeps none. */
    val totalHours: Long? get() = totalSeconds?.let { it / 3600 }
}

/**
 * The jobs of a character as the character page needs them.
 *
 * @param maxJobs Limit of the multijob script, asked through te_bridge (`getMultijobLimit`); `null` = the script
 *   does not say or the server is not reachable, then the page sets no limit and the script decides.
 * @param dbReachable `false` = the employments could not be read. Kept apart from "no jobs", otherwise an outage
 *   would look like an unemployed character.
 * @param problemKey Message for that (`fivem.char.jobs.db-unreachable`); `null` when [gap] explains it.
 * @param gap The schema mapping lacks the employments (entity `employment`): the page shows the note with the link
 *   to the database page instead of an error.
 */
data class CharacterJobsDto(
    val rows: List<MultiJobRow>,
    val maxJobs: Int?,
    val dbReachable: Boolean,
    val problemKey: String? = if (dbReachable) null else "fivem.char.jobs.db-unreachable",
    val gap: GameFeatureGap? = null,
) {
    val canAddMore: Boolean get() = dbReachable && (maxJobs == null || rows.size < maxJobs)

    /** Columns the page shows: only what at least one employment has (the mapping may lack the field). */
    val showHired: Boolean get() = rows.any { it.createdAt != null }
    val showDutyTime: Boolean get() = rows.any { it.totalSeconds != null || it.sessionCount != null }
    val showLastSeen: Boolean get() = rows.any { it.lastSeen != null }
    val showSuspended: Boolean get() = rows.any { it.suspended }
}
