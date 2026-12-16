package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id

@Entity
data class TemporaryVoiceChannel (
    var channelId: Long,
    var memberId: Long,
    var isSupportChannel: Boolean = false,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
)