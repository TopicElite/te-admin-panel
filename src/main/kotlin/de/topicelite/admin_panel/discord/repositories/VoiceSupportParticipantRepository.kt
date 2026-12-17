package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.VoiceSupportParticipant
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.util.Optional

interface VoiceSupportParticipantRepository : JpaRepository<VoiceSupportParticipant, Long> {
    fun findByChannelIdLong(channelIdLong: Long): List<VoiceSupportParticipant>
    fun findByChannelIdLongAndDiscordIdLong(channelIdLong: Long, discordIdLong: Long): Optional<VoiceSupportParticipant>

    /**
     * All supporter participations in a period: one row per supporter per channel. Basis of the exact voice support
     * count.
     */
    fun findByIsSupporterTrueAndJoinedAtBetween(
        from: LocalDateTime,
        to: LocalDateTime
    ): List<VoiceSupportParticipant>
}
