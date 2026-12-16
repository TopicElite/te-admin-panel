package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
data class VoiceSupportParticipant(
    var channelIdLong: Long = 0,
    var discordIdLong: Long = 0,
    var isSupporter: Boolean = false,
    var joinedAt: LocalDateTime = utcNow(),
    var leftAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null
)
