package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import java.time.LocalDateTime

@Embeddable
data class AnticheatMedia(
    @Column(name = "url", length = 1024)
    var url: String = "",

    @Column(name = "captured_at")
    var capturedAt: LocalDateTime = utcNow()
)
