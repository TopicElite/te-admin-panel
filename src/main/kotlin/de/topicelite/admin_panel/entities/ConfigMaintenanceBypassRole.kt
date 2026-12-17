package de.topicelite.admin_panel.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/** Discord role allowed to bypass the maintenance mode (pattern of ConfigQueueRanking). */
@Entity
@Table(name = "config_maintenance_bypass_roles")
data class ConfigMaintenanceBypassRole(
    @Column(unique = true)
    var discordRoleId: Long = 0,
    var label: String = "",

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ConfigMaintenanceBypassRole) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
