package de.topicelite.admin_panel.services.livemap

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.models.LiveMapPlayerView
import de.topicelite.admin_panel.models.PlayerPosition
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Service
class LiveMapEnrichmentService(
    private val userRepository: UserRepository,
    private val webUserRepository: WebUserRepository,
    private val fiveMUserRepository: FiveMUserRepository,
) {

    companion object {
        private const val RECENTLY_CONNECTED_MINUTES = 15L
        /** Same bound as `PlayerSessionSync.updatePlayTime`. */
        private const val MAX_SESSION_MINUTES = 24 * 60L
        private const val UNKNOWN_NAME = "Unbekannt"
    }

    /**
     * Adds play time, team status and player name from the database; FiveM leaves them out on purpose because the
     * panel has them anyway. Three queries per batch, not per player: the batch comes every four seconds.
     */
    fun enrich(positions: Collection<PlayerPosition>): List<LiveMapPlayerView> {
        val discordIds = positions.mapNotNull { it.discordIdLong() }
        if (discordIds.isEmpty()) return emptyList()

        val users = userRepository.findByDiscordIdLongIn(discordIds)
        val webUserByDiscordId = webUserRepository.findByUserIn(users).associateBy { it.user.discordIdLong }
        val fiveMUserByDiscordId = fiveMUserRepository.findByUserIdIn(users.mapNotNull { it.id }).associateBy { it.user.discordIdLong }
        val now = utcNow()

        return positions.mapNotNull { position ->
            val discordIdLong = position.discordIdLong() ?: return@mapNotNull null
            toView(position, webUserByDiscordId[discordIdLong], fiveMUserByDiscordId[discordIdLong], now)
        }
    }

    private fun toView(position: PlayerPosition, webUser: WebUser?, fiveMUser: FiveMUser?, now: LocalDateTime): LiveMapPlayerView {
        val lastJoin = fiveMUser?.lastJoin
        // "Admin" on the map means any team member with an active, unblocked account, not the narrower administrator flag.
        val isTeamMember = webUser != null && webUser.webUserActive && !webUser.blocked
        val liveSessionMinutes = lastJoin?.let { ChronoUnit.MINUTES.between(it, now).coerceIn(0, MAX_SESSION_MINUTES) } ?: 0L
        return LiveMapPlayerView(
            playerId = position.playerId,
            discordId = position.discordId,
            worldX = position.worldX,
            worldY = position.worldY,
            heading = position.heading,
            ping = position.ping,
            inVehicle = position.inVehicle,
            playerName = fiveMUser?.activeName ?: UNKNOWN_NAME,
            livePlayTimeMinutes = (fiveMUser?.playTime ?: 0L) + liveSessionMinutes,
            isAdmin = isTeamMember,
            // Without an in-game menu group the dot stays white, like a normal player.
            adminGroupColor = if (isTeamMember) webUser.icPermissionGroup?.color else null,
            recentlyConnected = lastJoin?.isAfter(now.minusMinutes(RECENTLY_CONNECTED_MINUTES)) ?: false,
        )
    }
}
