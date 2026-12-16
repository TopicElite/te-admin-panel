package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Support-Ticket ↔ Plane-Arbeitselement („An Plane übergeben“, `TicketPlaneService`).
 *
 * n:1 — eindeutig je Ticket, nicht je Arbeitselement: mehrere Tickets können am selben Element
 * hängen, ein Statuswechsel geht dann an alle. Nicht verwechseln mit [PlaneBugLink] (Bug-Forum).
 *
 * [resolvedAt] ≠ null heißt „Verknüpfung gelöst“ (Element in Plane gelöscht oder nicht mehr
 * lesbar). Die Zeile bleibt stehen; eine neue Übergabe desselben Tickets benutzt sie wieder.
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
    /** Kürzel wie `SCRIPTING-170`. */
    @Column(length = 40)
    var issueKey: String = "",
    /** Hat diese Übergabe das Element angelegt (sonst: an ein vorhandenes gehängt)? */
    var createdIssue: Boolean = false,
    var linkedByDiscordIdLong: Long = 0,
    var linkedAt: LocalDateTime = utcNow(),
    /** Zuletzt in den internen Thread gemeldeter Status — je (Element, Status) nur eine Meldung. */
    var lastNotifiedState: String? = null,
    var resolvedAt: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
