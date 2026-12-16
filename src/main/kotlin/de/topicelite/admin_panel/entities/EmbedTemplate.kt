package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Entity
data class EmbedTemplate(
    var name: String = "",
    var channelId: Long? = null,
    var channelName: String? = null,
    var accentColor: String = "#5865F2",
    @Column(length = Length.LONG32)
    var componentsJson: String = "[]",
    var discordCommandEnabled: Boolean = false,
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
