package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.GenerationType

@Entity
data class EmbedChannelPermission(
    @ManyToOne
    var webUser: WebUser = WebUser(),
    var channelId: Long = 0L,
    var channelName: String = "",
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
