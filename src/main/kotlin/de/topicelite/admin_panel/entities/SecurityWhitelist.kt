package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.*
import java.time.LocalDateTime

@Entity
@Table(name = "security_whitelist")
class SecurityWhitelist(
    @OneToOne
    var user: User? = null,

    var reason: String = "",

    @ManyToOne
    var whitelistedBy: User? = null,

    var whitelistedAt: LocalDateTime = utcNow(),

    var bypassAccountAge: Boolean = false,
    var bypassCheaterStats: Boolean = false,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SecurityWhitelist) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
