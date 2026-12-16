package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.EmbedChannelPermission
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.jpa.repository.JpaRepository

interface EmbedChannelPermissionRepository : JpaRepository<EmbedChannelPermission, Long> {
    fun findByWebUser(webUser: WebUser): List<EmbedChannelPermission>
    fun existsByWebUserAndChannelId(webUser: WebUser, channelId: Long): Boolean
    fun existsByWebUser(webUser: WebUser): Boolean
    fun findAllByOrderByWebUserAscChannelNameAsc(): List<EmbedChannelPermission>
    fun deleteByWebUserAndChannelId(webUser: WebUser, channelId: Long)
    fun deleteByWebUser(webUser: WebUser)
}
