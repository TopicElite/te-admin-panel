package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Support ticket ↔ Plane work item ("hand over to Plane", `TicketPlaneService`).
 *
 * n:1, unique per ticket, not per work item: several tickets may hang on the same item, and a status change
 * then goes to all of them. Not to be confused with [PlaneBugLink] (bug forum).
 *
 * [resolvedAt] ≠ null means "link dissolved" (item deleted in Plane or no longer readable). The row stays;
 * a new handover of the same ticket reuses it.
 */
@Entity
data class PlaneTicketLink(
    @Column(unique = true)
    var ticketId: Long = 0,
    var ticketNumber: Long = 0,
    @Column(length = 36)
    var planeIssueId: String = "",
    @Column(length = 36)
    var planeProjectId: String = "",
    /** Key like `PROJ-170`. */
    @Column(length = 40)
    var issueKey: String = "",
    /** Whether this handover created the item (otherwise attached to an existing one). */
    var createdIssue: Boolean = false,
    var linkedByDiscordIdLong: Long = 0,
    var linkedAt: LocalDateTime = utcNow(),
    /** Status last reported to the internal thread; only one notice per (item, status). */
    var lastNotifiedState: String? = null,
    var resolvedAt: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
