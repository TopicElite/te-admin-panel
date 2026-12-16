package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.*
import java.time.LocalDateTime

@Entity
@Table(name = "cheater_stats_entries")
data class CheaterStatsEntry(
    @ManyToOne
    var user: User,

    var serverId: String,
    var serverName: String,
    var joinedAt: LocalDateTime? = null,

    @ElementCollection(fetch = FetchType.EAGER)
    var roles: MutableList<CheaterStatsRole> = mutableListOf(),

    var detectedAt: LocalDateTime,
    var lastChecked: LocalDateTime,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CheaterStatsEntry) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}

@Embeddable
data class CheaterStatsRole(
    var roleId: String = "",
    var roleName: String = "",
    var roleDetected: LocalDateTime = utcNow()
)
