package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.EmbedChannelPermission
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.EmbedChannelPermissionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class EmbedChannelPermissionService(
    private val embedChannelPermissionRepository: EmbedChannelPermissionRepository,
) {
    fun getPermissionsForUser(webUser: WebUser): List<EmbedChannelPermission> {
        return embedChannelPermissionRepository.findByWebUser(webUser)
    }

    fun getAllPermissions(): List<EmbedChannelPermission> {
        return embedChannelPermissionRepository.findAllByOrderByWebUserAscChannelNameAsc()
    }

    fun hasAnyPermission(webUser: WebUser): Boolean {
        return embedChannelPermissionRepository.existsByWebUser(webUser)
    }

    fun hasPermissionForChannel(webUser: WebUser, channelId: Long): Boolean {
        return embedChannelPermissionRepository.existsByWebUserAndChannelId(webUser, channelId)
    }

    fun addPermission(webUser: WebUser, channelId: Long, channelName: String): EmbedChannelPermission {
        if (embedChannelPermissionRepository.existsByWebUserAndChannelId(webUser, channelId)) {
            return embedChannelPermissionRepository.findByWebUser(webUser)
                .first { it.channelId == channelId }
        }
        return embedChannelPermissionRepository.save(
            EmbedChannelPermission(webUser = webUser, channelId = channelId, channelName = channelName)
        )
    }

    fun removePermission(id: Long) {
        embedChannelPermissionRepository.deleteById(id)
    }

    fun setChannelsForUser(webUser: WebUser, channelIds: List<Long>, guildChannelMap: Map<Long, String>) {
        embedChannelPermissionRepository.deleteByWebUser(webUser)
        channelIds.forEach { channelId ->
            val name = guildChannelMap[channelId] ?: return@forEach
            embedChannelPermissionRepository.save(
                EmbedChannelPermission(webUser = webUser, channelId = channelId, channelName = "#$name")
            )
        }
    }
}
