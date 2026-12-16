package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ConfigMaintenance
import de.topicelite.admin_panel.entities.ConfigMaintenanceBypassRole
import de.topicelite.admin_panel.entities.ConfigMaintenanceBypassUser
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ConfigMaintenanceRepository : JpaRepository<ConfigMaintenance, Long> {

    @Query("SELECT c FROM ConfigMaintenance c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): ConfigMaintenance?
}

interface ConfigMaintenanceBypassRoleRepository : JpaRepository<ConfigMaintenanceBypassRole, Long> {
    fun existsByDiscordRoleId(discordRoleId: Long): Boolean
    fun findAllByOrderByLabelAsc(): List<ConfigMaintenanceBypassRole>
}

interface ConfigMaintenanceBypassUserRepository : JpaRepository<ConfigMaintenanceBypassUser, Long> {
    fun existsByUserId(userId: Long): Boolean

    @Query("SELECT b FROM ConfigMaintenanceBypassUser b JOIN FETCH b.user u ORDER BY u.username ASC")
    fun findAllWithUser(): List<ConfigMaintenanceBypassUser>
}
