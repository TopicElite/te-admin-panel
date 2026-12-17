package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

/**
 * Already processed events from the `te_bridge` queue (join/leave, character login/logout, duty, immigration,
 * admin log, bans, …). te_bridge resends an event when the response is missing, even if the panel already
 * stored it; the repeat is recognized by `eventId` and dropped. Cleaned up by `FiveMApiEventService.cleanup()`.
 */
@Entity
@Table(name = "fivem_api_events")
data class FiveMApiEvent(
    @Id
    @Column(length = 64)
    var eventId: String = "",

    @Column(length = 32)
    var eventType: String = "",

    /** Time in game (from `occurredAt`), not the arrival. */
    var occurredAt: LocalDateTime = utcNow(),

    var receivedAt: LocalDateTime = utcNow(),
)
