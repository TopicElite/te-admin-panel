package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.TemporaryVoiceChannel
import org.springframework.data.jpa.repository.JpaRepository

interface TemporaryVoiceChannelRepository: JpaRepository<TemporaryVoiceChannel, Long> {

    fun findByChannelId(channelId: Long): TemporaryVoiceChannel?

    fun findByMemberId(memberId: Long): List<TemporaryVoiceChannel>
}