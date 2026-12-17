package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.RoadmapSection
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Roadmap item. With a ticket, title, status and area module belong to Plane (fields `plane*`), while
 * release and player texts belong to the panel. Without a ticket the panel manages everything itself.
 */
@Entity
data class RoadmapItem(
    @Column(unique = true, length = 40)
    var ticketKey: String? = null,
    var planeProjectId: String? = null,
    var planeIssueId: String? = null,
    var planeTitle: String? = null,
    var planeState: String? = null,
    var planeStateGroup: String? = null,
    @Column(length = 1000)
    var planeLabels: String? = null,
    var planeArea: String? = null,
    @Column(nullable = false)
    var labelCandidate: Boolean = false,
    @Column(nullable = false)
    var manuallyLinked: Boolean = false,
    @Column(nullable = false)
    var missingInPlane: Boolean = false,
    var playerTitle: String? = null,
    @Column(length = Length.LONG32)
    var websiteText: String? = null,
    var areaOverride: String? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    var manualSection: RoadmapSection? = null,
    @Column(nullable = false)
    var published: Boolean = false,
    var publishedBy: String? = null,
    var publishedAt: LocalDateTime? = null,
    var changelogSentAt: LocalDateTime? = null,
    var releasedBy: String? = null,
    var lastSyncedAt: LocalDateTime? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val area: String? get() = areaOverride?.takeIf { it.isNotBlank() } ?: planeArea

    val inRoadmap: Boolean get() = ticketKey == null || labelCandidate || manuallyLinked
}
