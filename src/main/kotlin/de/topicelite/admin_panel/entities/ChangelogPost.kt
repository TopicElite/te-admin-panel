package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/** Ein gesendeter Changelog: alle `sent_embed`-Teile in ihrer Reihenfolge. Grundlage der Website in Stufe 3. */
@Entity
data class ChangelogPost(
    var sentAt: LocalDateTime = utcNow(),
    var sentBy: String? = null,
    @Column(length = 500)
    var sentEmbedIds: String = "",
    var firstMessageId: Long? = null,
    var entryCount: Int = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
