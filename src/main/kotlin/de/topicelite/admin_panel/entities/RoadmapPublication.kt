package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import java.time.LocalDate
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/** Ein Stand der Roadmap, so wie er per „Roadmap aktualisieren“ in Discord und auf die Website ging. */
@Entity
data class RoadmapPublication(
    var publishedAt: LocalDateTime = utcNow(),
    var publishedBy: String? = null,
    var snapshotDate: LocalDate = SystemTime.today(),
    @Column(length = Length.LONG32)
    var snapshotJson: String = "[]",
    var messageUrl: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
