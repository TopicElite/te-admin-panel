package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime

/**
 * Bereits verarbeitete Ereignisse aus der Warteschlange von `te_bridge` (Join/Leave,
 * Charakter-Login/-Logout, Duty, Einreise, Admin-Log, Banns, …). te_bridge schickt ein Ereignis erneut, wenn die Antwort ausbleibt —
 * auch dann, wenn das Panel es schon gespeichert hatte. An der `eventId` wird die Wiederholung
 * erkannt und verworfen. Aufgeräumt von `FiveMApiEventService.cleanup()`.
 */
@Entity
@Table(name = "fivem_api_events")
data class FiveMApiEvent(
    @Id
    @Column(length = 64)
    var eventId: String = "",

    @Column(length = 32)
    var eventType: String = "",

    /** Zeitpunkt im Spiel (aus `occurredAt`), nicht der Eingang. */
    var occurredAt: LocalDateTime = utcNow(),

    var receivedAt: LocalDateTime = utcNow(),
)
