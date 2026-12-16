package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SecurityConfig
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface SecurityConfigRepository : JpaRepository<SecurityConfig, Long> {

    @Query("SELECT c FROM SecurityConfig c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): SecurityConfig?
}
