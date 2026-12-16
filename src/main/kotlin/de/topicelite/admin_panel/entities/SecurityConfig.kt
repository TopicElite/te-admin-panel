package de.topicelite.admin_panel.entities

import jakarta.persistence.*

@Entity
@Table(name = "config_security")
class SecurityConfig(
    var minAccountAgeDays: Int = 14,
    var accountAgeCheckEnabled: Boolean = true,
    var accountAgeAutoBan: Boolean = true,
    /** Ban from the Discord server (7 days of messages deleted) when someone joins it with a too young account. */
    var accountAgeDiscordBan: Boolean = true,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SecurityConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: 0
    }
}
