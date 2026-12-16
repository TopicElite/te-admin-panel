package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/**
 * Einzelner User, der den Wartungsmodus umgehen darf — unabhängig von seinen Discord-Rollen.
 */
@Entity
@Table(name = "config_maintenance_bypass_users")
class ConfigMaintenanceBypassUser(
    @ManyToOne
    @JoinColumn(name = "user_id", unique = true)
    var user: User? = null,

    var note: String = "",

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ConfigMaintenanceBypassUser) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
