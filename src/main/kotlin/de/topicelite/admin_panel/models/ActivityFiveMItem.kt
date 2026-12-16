package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.entities.FiveMCharacterEvent
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.enums.ActivityType
import de.topicelite.admin_panel.enums.FiveMCharacterEventType
import de.topicelite.admin_panel.enums.FiveMUserEventType
import java.time.LocalDateTime

data class ActivityFiveMItem(
    val type: ActivityType,
    val timeStamp: LocalDateTime,
    val playerId: String?,
    val playerName: String?,
    val affectedUserDiscordId: Long?,
    val affectedUserName: String?,
    var message: String? = null,
) {
    companion object {
        fun fromFiveMUserEvent(fiveMUserEvent: FiveMUserEvent): ActivityFiveMItem {
            val activityType = when (fiveMUserEvent.eventType) {
                FiveMUserEventType.JOIN -> ActivityType.FIVEM_EVENT_JOIN
                FiveMUserEventType.LEAVE -> ActivityType.FIVEM_EVENT_LEAVE
            }
            val item = ActivityFiveMItem(
                type = activityType,
                timeStamp = fiveMUserEvent.timestamp,
                playerId = fiveMUserEvent.playerId,
                playerName = fiveMUserEvent.playerName,
                affectedUserDiscordId = fiveMUserEvent.fiveMUser.user.discordIdLong,
                affectedUserName = fiveMUserEvent.fiveMUser.user.username
            )
            if (activityType == ActivityType.FIVEM_EVENT_LEAVE) item.message = "Grund: ${fiveMUserEvent.leaveReason} | Ressource: ${fiveMUserEvent.leaveResource} | Client Drop Reason: ${fiveMUserEvent.leaveClientDropReason}"
            return item
        }

        fun fromFiveMCharacterEvent(fiveMCharacterEvent: FiveMCharacterEvent): ActivityFiveMItem {
            val activityType = when (fiveMCharacterEvent.eventType) {
                FiveMCharacterEventType.JOIN -> ActivityType.FIVEM_CHAR_JOIN
                FiveMCharacterEventType.LEAVE -> ActivityType.FIVEM_CHAR_LEAVE
            }

            return ActivityFiveMItem(
                type = activityType,
                timeStamp = fiveMCharacterEvent.timestamp,
                playerId = fiveMCharacterEvent.playerId,
                playerName = fiveMCharacterEvent.playerName,
                affectedUserName = fiveMCharacterEvent.fiveMUser.user.username,
                affectedUserDiscordId = fiveMCharacterEvent.fiveMUser.user.discordIdLong,
                message = "Character Id: ${fiveMCharacterEvent.charId}"
            )
        }
    }
}