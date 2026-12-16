package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Verknuepft ein Plane-Arbeitselement mit dem Discord-Thread, aus dem es entstand.
 *
 * Ohne diese Zuordnung ist kein Rueckkanal moeglich: der Plane-Webhook liefert nur
 * die Arbeitselement-ID, und eine Thread-Antwort kennt nur die Thread-ID. Beide
 * Richtungen brauchen die jeweils andere Haelfte.
 *
 * Bewusst eine eigene Tabelle statt eines Feldes am Ticket: Bugmeldungen haben mit
 * dem Ticket-System nichts zu tun.
 */
@Entity
data class PlaneBugLink(

    /** UUID des Arbeitselements in Plane. */
    @Column(unique = true, length = 36)
    var planeIssueId: String,

    /** UUID des Plane-Projekts — fuer API-Aufrufe, die den Projektpfad brauchen. */
    @Column(length = 36)
    var planeProjectId: String,

    /** Discord-Forenbeitrag (Thread). */
    @Column(unique = true)
    var discordThreadIdLong: Long,

    /** Discord-ID der Person, die gemeldet hat — fuer Erwaehnungen im Thread. */
    var reporterDiscordIdLong: Long,

    var createdAt: LocalDateTime = utcNow(),

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
)
