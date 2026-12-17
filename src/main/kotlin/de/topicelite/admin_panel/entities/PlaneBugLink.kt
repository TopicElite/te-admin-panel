package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Links a Plane work item to the Discord thread it came from.
 *
 * Without this mapping there is no back channel: the Plane webhook only delivers the work item ID, and a
 * thread reply only knows the thread ID. Each direction needs the other half.
 *
 * Deliberately its own table instead of a field on the ticket: bug reports are unrelated to the ticket
 * system.
 */
@Entity
data class PlaneBugLink(

    /** UUID of the work item in Plane. */
    @Column(unique = true, length = 36)
    var planeIssueId: String,

    /** UUID of the Plane project, for API calls that need the project path. */
    @Column(length = 36)
    var planeProjectId: String,

    /** Discord forum post (thread). */
    @Column(unique = true)
    var discordThreadIdLong: Long,

    /** Discord ID of the reporter, for mentions in the thread. */
    var reporterDiscordIdLong: Long,

    var createdAt: LocalDateTime = utcNow(),

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
)
