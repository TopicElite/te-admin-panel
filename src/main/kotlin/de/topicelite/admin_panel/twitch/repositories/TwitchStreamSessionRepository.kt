package de.topicelite.admin_panel.twitch.repositories

import de.topicelite.admin_panel.twitch.entities.TwitchStreamSession
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.util.Optional

interface TwitchStreamSessionRepository : JpaRepository<TwitchStreamSession, Long> {

    /** Die laufende Session — es kann je Streamer nur eine geben. */
    fun findByStreamerAndEndedAtIsNull(streamer: TwitchStreamer): Optional<TwitchStreamSession>

    /**
     * Sessions einer Kalenderwoche. Gefiltert wird über [TwitchStreamSession.startedAt], ein Stream
     * zählt also vollständig in die Woche, in der er **begonnen** hat — ein Stream über Mitternacht
     * am Sonntag bleibt in der alten Woche. Ein Split wäre bei den Zeiten möglich, bei den
     * Ø-Zuschauern aber nicht: die Aggregatspalten lassen sich nicht auf zwei Wochen aufteilen.
     */
    fun findByStreamerAndStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAtDesc(
        streamer: TwitchStreamer,
        from: LocalDateTime,
        to: LocalDateTime,
    ): List<TwitchStreamSession>

    /** Historie-Tabelle der Detailseite (Pageable steuert das Limit). */
    fun findByStreamerOrderByStartedAtDesc(
        streamer: TwitchStreamer,
        pageable: Pageable,
    ): List<TwitchStreamSession>

    /** „Zuletzt live" — die jüngste Session, egal ob abgeschlossen oder laufend. */
    fun findFirstByStreamerOrderByStartedAtDesc(streamer: TwitchStreamer): Optional<TwitchStreamSession>

    fun deleteByStreamer(streamer: TwitchStreamer)
}
