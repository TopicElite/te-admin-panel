package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.VoiceSupportParticipant
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.util.Optional

interface VoiceSupportParticipantRepository : JpaRepository<VoiceSupportParticipant, Long> {
    fun findByChannelIdLong(channelIdLong: Long): List<VoiceSupportParticipant>
    fun findByChannelIdLongAndDiscordIdLong(channelIdLong: Long, discordIdLong: Long): Optional<VoiceSupportParticipant>

    /**
     * Alle Supporter-Teilnahmen in einem Zeitraum — eine Zeile je Supporter je Channel, also
     * dieselbe Zähleinheit wie der frühere Wochenzähler. Basis der exakten Voice-Support-Zahl.
     */
    fun findByIsSupporterTrueAndJoinedAtBetween(
        from: LocalDateTime,
        to: LocalDateTime
    ): List<VoiceSupportParticipant>
}
