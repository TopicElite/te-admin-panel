package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordRolePanel
import org.springframework.data.jpa.repository.JpaRepository

interface DiscordRolePanelRepository : JpaRepository<DiscordRolePanel, Long> {

    fun findAllByOrderBySortOrderAscIdAsc(): List<DiscordRolePanel>

    /** Call only with messageId != 0: 0 ("never sent") can match several panels. */
    fun findByMessageId(messageId: Long): DiscordRolePanel?
}
