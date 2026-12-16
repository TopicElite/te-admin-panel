package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordRolePanel
import org.springframework.data.jpa.repository.JpaRepository

interface DiscordRolePanelRepository : JpaRepository<DiscordRolePanel, Long> {

    fun findAllByOrderBySortOrderAscIdAsc(): List<DiscordRolePanel>

    /** Nur mit messageId != 0 aufrufen — 0 („nie gesendet") kann auf mehrere Panels passen. */
    fun findByMessageId(messageId: Long): DiscordRolePanel?
}
