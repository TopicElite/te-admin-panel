package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.enums.ActivityType
import de.topicelite.admin_panel.enums.FiveMUserEventType
import de.topicelite.admin_panel.models.ActivePlayerList
import de.topicelite.admin_panel.models.ActivityFiveMItem
import de.topicelite.admin_panel.models.PlayerDrop
import de.topicelite.admin_panel.models.PlayerIds
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Online-Status und Spielzeit der Spieler: Leave aus der Ereignis-Warteschlange von te_bridge und der
 * Abgleich mit der Spielerliste des Servers. Baut [FiveMUserService] selbst.
 *
 * @param slotOf Slot eines Charakters aus seiner Kennung ([FiveMUserService.slotOfCharacter])
 */
internal class PlayerSessionSync(
    private val fiveMUserRepository: FiveMUserRepository,
    private val fiveMCharacterEventService: FiveMCharacterEventService,
    private val userService: UserService,
    private val eventPublisher: ApplicationEventPublisher,
    private val slotOf: (String?) -> Int?,
) {
    private val logger = LoggerFactory.getLogger(FiveMUserService::class.java)

    /**
     * @param now echter Zeitpunkt des Leaves (bei nachgelieferten Ereignissen aus der Warteschlange
     *   von te_bridge in der Vergangenheit) — Spielzeit und Charakter-Leave rechnen damit
     * @param live `false` = nachgeliefert: kein SSE-Push
     */
    fun drop(playerDrop: PlayerDrop, now: LocalDateTime, live: Boolean): Boolean {
        if (playerDrop.playerId == 0L || playerDrop.playerId == null) return false
        val fiveMUserList =  fiveMUserRepository.findByActiveId(playerDrop.playerId.toString())
        if (fiveMUserList.isEmpty()) return false

        fiveMUserList.forEach { fiveMUser ->
            fiveMUser.events.add(FiveMUserEvent(
                fiveMUser = fiveMUser,
                eventType = FiveMUserEventType.LEAVE,
                timestamp = now,
                playerId = playerDrop.playerId.toString(),
                playerName = playerDrop.playerName?: fiveMUser.activeName?: "",
                leaveReason = playerDrop.reason,
                leaveResource = playerDrop.resource,
                leaveClientDropReason = playerDrop.clientDropReason,
            ))

            updatePlayTime(fiveMUser, now)

            if(fiveMUser.activeChar != null) {
                val charId = slotOf(fiveMUser.activeChar) ?: 0
                fiveMCharacterEventService.logCharacterLeave(fiveMUser, charId, playerDrop.playerName?: fiveMUser.activeName?: "", playerDrop.playerId.toString(), now, live)
                fiveMUser.activeChar = null
            }

            fiveMUser.activeId = null
            fiveMUser.activeName = null

            fiveMUserRepository.save(fiveMUser)

            if (live) eventPublisher.publishEvent(ActivityFiveMItem(
                type = ActivityType.FIVEM_EVENT_LEAVE,
                timeStamp = now,
                playerId = playerDrop.playerId.toString(),
                playerName = playerDrop.playerName,
                affectedUserDiscordId = fiveMUser.user.discordIdLong,
                affectedUserName = fiveMUser.user.username,
                message = "Grund: ${playerDrop.reason} | Ressource: ${playerDrop.resource} | Client Drop Reason: ${playerDrop.clientDropReason}"
            ))
        }
        return true
    }

    private fun updatePlayTime(fiveMUser: FiveMUser, now: LocalDateTime) {
        // Letztes Join VOR dem Leave — bei nachgelieferten Leaves liegt `now` in der Vergangenheit
        val lastJoin = fiveMUser.events
            .filter { it.eventType == FiveMUserEventType.JOIN && !it.timestamp.isAfter(now) }
            .maxByOrNull { it.timestamp }
            ?: return

        val sessionMinutes = ChronoUnit.MINUTES.between(lastJoin.timestamp, now)
            .coerceIn(0, MAX_SESSION_MINUTES)

        fiveMUser.playTime += sessionMinutes
    }

    /**
     * Gleicht die Spielerliste des Servers mit den im Panel als online geführten Spielern ab: wer fehlt,
     * bekommt ein Leave, wer neu ist, ein Join, bei allen übrigen werden Server-ID, Name und Charakter
     * nachgezogen.
     */
    fun sync(activePlayers: List<ActivePlayerList>) {
        val now = utcNow()
        val serverPlayersByDiscordId = activePlayers
            .mapNotNull { player -> player.discordId?.removePrefix("discord:")?.toLongOrNull()?.let { it to player } }
            .toMap()
        val activeDbUsers = fiveMUserRepository.findByActiveIdIsNotNull()

        activeDbUsers.filter { it.user.discordIdLong !in serverPlayersByDiscordId.keys }
            .forEach { leaveMissingPlayer(it, now) }

        val activeDbDiscordIds = activeDbUsers.map { it.user.discordIdLong }.toSet()
        serverPlayersByDiscordId.filterKeys { it !in activeDbDiscordIds }
            .forEach { (discordIdLong, player) -> joinUnknownPlayer(discordIdLong, player) }

        activeDbUsers.forEach { fiveMUser ->
            serverPlayersByDiscordId[fiveMUser.user.discordIdLong]?.let { syncOnlinePlayer(fiveMUser, it) }
        }
    }

    /** Im Panel online, auf dem Server nicht mehr: Leave-Ereignis und Spielzeit. */
    private fun leaveMissingPlayer(fiveMUser: FiveMUser, now: LocalDateTime) {
        logger.info("[PlayerListSync] Player ${fiveMUser.user.username} (${fiveMUser.user.discordIdLong}) no longer on the server - creating leave event")
        fiveMUser.events.add(FiveMUserEvent(
            fiveMUser = fiveMUser,
            eventType = FiveMUserEventType.LEAVE,
            timestamp = now,
            playerId = fiveMUser.activeId,
            playerName = fiveMUser.activeName?: "",
            leaveReason = "Player List Sync: Spieler war nicht mehr online.",
            leaveResource = "admin_panel",
            leaveClientDropReason = "",
        ))
        updatePlayTime(fiveMUser, now)
        if (fiveMUser.activeChar != null) {
            slotOf(fiveMUser.activeChar)?.let { charId ->
                fiveMCharacterEventService.logCharacterLeave(fiveMUser, charId, fiveMUser.user.username, fiveMUser.activeId ?: "")
            }
            fiveMUser.activeChar = null
        }
        fiveMUser.activeId = null
        fiveMUser.activeName = null
        fiveMUserRepository.save(fiveMUser)
    }

    /** Auf dem Server, im Panel nicht online: Join wie beim echten Verbinden. */
    private fun joinUnknownPlayer(discordIdLong: Long, player: ActivePlayerList) {
        logger.info("[PlayerListSync] Player $discordIdLong on the server but not active in the tool - creating join event")
        userService.saveAPIPlayerJoinInformations(PlayerIds(
            playerName = player.playerName,
            discordId = "discord:${discordIdLong}",
            license1Id = player.license1Id,
            license2Id = player.license2Id,
            steamId = player.steamId,
            fiveMId = player.fiveMId,
            xblId = player.xblId,
            liveId = player.liveId,
            hardwareIds = player.hardwareIds,
            id = player.playerId?.toString(),
        ))
    }

    /**
     * In beiden Listen: Server-ID (ändert sich nach einem Restart), Name und Charakter nachziehen.
     * Ohne Slot in der Kennung (QBCore `citizenid`) erkennt der Abgleich nur „noch kein Charakter“,
     * keinen Wechsel.
     */
    private fun syncOnlinePlayer(fiveMUser: FiveMUser, serverPlayer: ActivePlayerList) {
        val serverCharId = serverPlayer.charId ?: return
        if (serverCharId == NO_CHARACTER) return

        serverPlayer.playerId?.toString()?.let { if (fiveMUser.activeId != it) fiveMUser.activeId = it }
        serverPlayer.playerName?.let { if (fiveMUser.activeName != it) fiveMUser.activeName = it }

        val currentCharId = slotOf(fiveMUser.activeChar)
        val name = fiveMUser.user.username
        if (currentCharId != null && currentCharId != serverCharId) {
            fiveMCharacterEventService.logCharacterLeave(fiveMUser, currentCharId, name, fiveMUser.activeId ?: "")
            fiveMCharacterEventService.logCharacterJoin(fiveMUser, serverCharId, name, fiveMUser.activeId ?: "")
        } else if (currentCharId == null && fiveMUser.activeChar == null) {
            fiveMCharacterEventService.logCharacterJoin(fiveMUser, serverCharId, name, fiveMUser.activeId ?: "")
        }
        fiveMUserRepository.save(fiveMUser)
    }

    private companion object {
        /** Längste Sitzung, die als Spielzeit zählt (24 Stunden) — schützt vor einem verlorenen Leave. */
        const val MAX_SESSION_MINUTES = 1440L
        /** `charId` der Spielerliste, solange der Spieler noch keinen Charakter gewählt hat. */
        const val NO_CHARACTER = 0
    }
}
