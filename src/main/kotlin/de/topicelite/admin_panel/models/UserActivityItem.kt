package de.topicelite.admin_panel.models

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.FiveMCharacterEvent
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.enums.DiscordSanctionSource
import de.topicelite.admin_panel.enums.DiscordSanctionType
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.entities.UserObservationHistory
import de.topicelite.admin_panel.entities.UserTempBan
import de.topicelite.admin_panel.entities.UserWarn
import de.topicelite.admin_panel.entities.ImmigrationLog
import de.topicelite.admin_panel.entities.UserWhitelist
import de.topicelite.admin_panel.enums.ActivityType
import de.topicelite.admin_panel.enums.FiveMCharacterEventType
import de.topicelite.admin_panel.enums.FiveMUserEventType
import java.time.LocalDateTime

data class ActivityItem(
    var type: ActivityType,
    var reason: String,
    var timeStamp: LocalDateTime,
    var fromUser: User?,
    var affectedUser: User?,
    var endTimeStamp: LocalDateTime? = null, // Only for TempBan
    var id: Long? = null, // Only for Whitelist, Warn, TempBan, Ban
    var revokeTimeStamp: LocalDateTime? = null, // Only for Whitelist, Warn, TempBan, Ban
    var revokeReason: String? = null,
    var revokedByUser: User? = null, // User who revoked the action
    var copied: Boolean? = false,
    var copiedFromUsername: String? = null,
    var copiedFromDiscordIdLong: Long? = null,
    var deleted: Boolean = false,
    var activated: Boolean = true,
    var charName: String? = null,
    var charIdentifier: String? = null,
    var immigrationSource: String? = null,
    /** Discord sanction still active: the card offers "lift" (not for expired timeouts). */
    var revocable: Boolean = false,
    /** Evidence links of a Discord sanction (`UserDiscordSanction.evidenceLinks()`), otherwise empty. */
    var evidenceLinks: List<String> = emptyList(),
    /** Sanction ids from txAdmin and the anti-cheat; the pages label them in the reader's language. */
    var txAdminId: String? = null,
    var antiCheatId: String? = null,
) {
    /** A temporary ban past its end: marked as expired, without "lift ban". */
    val expired: Boolean
        get() = type == ActivityType.TEMP_BAN && endTimeStamp?.isBefore(utcNow()) == true

    companion object {
        fun fromWarn(warn: UserWarn): ActivityItem {
            val warnReason = warn.reason
            return withIds(if(warn.revoked) {
                ActivityItem(
                    type = ActivityType.WARN_REVOKED,
                    reason = warnReason,
                    timeStamp = warn.timeStamp,
                    fromUser = warn.fromUser,
                    revokeReason = warn.revokedReason,
                    revokeTimeStamp = warn.revokedDateTime,
                    affectedUser = warn.affectedUser,
                    revokedByUser = warn.revokedBy,
                )
            } else {
                ActivityItem(
                    type = if (warn.verbal) ActivityType.VERBAL_WARN else ActivityType.WARN,
                    reason = warnReason,
                    timeStamp = warn.timeStamp,
                    fromUser = warn.fromUser,
                    id = warn.id,
                    affectedUser = warn.affectedUser,
                )
            }, warn.txAdminId, null)
        }

        private fun withIds(item: ActivityItem, txAdminId: String?, antiCheatId: String?): ActivityItem = item.apply {
            this.txAdminId = txAdminId?.takeIf { it.isNotBlank() }
            this.antiCheatId = antiCheatId?.takeIf { it.isNotBlank() }
        }

        fun fromTempBan(tempBan: UserTempBan): ActivityItem {
            val tempBanReason = tempBan.reason ?: ""
            return withIds(if (tempBan.revoked) {
                ActivityItem(
                    type = ActivityType.TEMP_BAN_REVOKED,
                    reason = tempBanReason,
                    timeStamp = tempBan.timeStamp,
                    fromUser = tempBan.fromUser,
                    endTimeStamp = tempBan.endTimeStamp,
                    revokeReason = tempBan.revokedReason,
                    revokeTimeStamp = tempBan.revokedDateTime,
                    affectedUser = tempBan.affectedUser,
                    revokedByUser = tempBan.revokedBy,
                )
            } else {
                ActivityItem(
                    type = ActivityType.TEMP_BAN,
                    reason = tempBanReason,
                    timeStamp = tempBan.timeStamp,
                    fromUser = tempBan.fromUser,
                    endTimeStamp = tempBan.endTimeStamp,
                    id = tempBan.id,
                    affectedUser = tempBan.affectedUser,
                    copied = tempBan.copiedFromBan != null,
                    copiedFromUsername = tempBan.copiedFromBan?.affectedUser?.username,
                    copiedFromDiscordIdLong = tempBan.copiedFromBan?.affectedUser?.discordIdLong,
                )
            }, tempBan.txAdminId, tempBan.antiCheatId)
        }

        fun fromBan(ban: UserBan): ActivityItem {
            val banReason = ban.reason ?: ""
            return withIds(if (ban.revoked) {
                ActivityItem(
                    type = ActivityType.BAN_REVOKED,
                    reason = banReason,
                    timeStamp = ban.timeStamp,
                    fromUser = ban.fromUser,
                    revokeReason = ban.revokedReason,
                    revokeTimeStamp = ban.revokedDateTime,
                    affectedUser = ban.affectedUser,
                    revokedByUser = ban.revokedBy,
                )
            } else {
                ActivityItem(type = ActivityType.BAN,
                    reason = banReason,
                    timeStamp = ban.timeStamp,
                    fromUser = ban.fromUser,
                    id = ban.id,
                    affectedUser = ban.affectedUser,
                    copied = ban.copiedFromBan != null,
                    copiedFromUsername = ban.copiedFromBan?.affectedUser?.username,
                    copiedFromDiscordIdLong = ban.copiedFromBan?.affectedUser?.discordIdLong,
                )
            }, ban.txAdminId, ban.antiCheatId)
        }

        fun fromDiscordSanction(sanction: UserDiscordSanction): ActivityItem {
            var reason = sanction.reason ?: ""
            if (sanction.source != DiscordSanctionSource.PANEL)
                reason += "\n\nQuelle: ${sanction.source.displayName}"
            val timeout = sanction.type == DiscordSanctionType.TIMEOUT
            return ActivityItem(
                type = when {
                    timeout && sanction.revoked -> ActivityType.DISCORD_TIMEOUT_REVOKED
                    timeout -> ActivityType.DISCORD_TIMEOUT
                    sanction.revoked -> ActivityType.DISCORD_BAN_REVOKED
                    else -> ActivityType.DISCORD_BAN
                },
                reason = reason,
                timeStamp = sanction.timeStamp,
                fromUser = sanction.fromUser,
                affectedUser = sanction.affectedUser,
                endTimeStamp = sanction.endTimeStamp,
                id = sanction.id,
                revokeTimeStamp = sanction.revokedDateTime,
                revokeReason = sanction.revokedReason,
                revokedByUser = sanction.revokedBy,
                revocable = !sanction.revoked &&
                    (sanction.endTimeStamp == null || sanction.endTimeStamp!!.isAfter(utcNow())),
                evidenceLinks = sanction.evidenceLinks(),
            )
        }

        fun fromWhitelist(whitelist: UserWhitelist): ActivityItem {
            return if(whitelist.revoked) {
                ActivityItem(
                    type = ActivityType.WHITELISTED_REVOKE,
                    reason = "",
                    timeStamp = whitelist.timeStamp,
                    fromUser = whitelist.fromUser,
                    revokeTimeStamp = whitelist.revokedDateTime,
                    revokeReason = whitelist.revokedReason,
                    affectedUser = whitelist.affectedUser,
                    revokedByUser = whitelist.revokedBy,
                )
            } else {
                ActivityItem(
                    type = ActivityType.WHITELISTED,
                    reason = "",
                    timeStamp = whitelist.timeStamp,
                    fromUser = whitelist.fromUser,
                    id = whitelist.id,
                    affectedUser = whitelist.affectedUser,
                )
            }
        }

        fun fromDiscordJoin(joinDate: LocalDateTime): ActivityItem {
            return ActivityItem(
                type = ActivityType.DISCORD_JOIN,
                reason = "Discord Server beigetreten",
                timeStamp = joinDate,
                fromUser = null,
                affectedUser = null,
            )
        }

        fun fromDiscordLeave(leaveDate: LocalDateTime): ActivityItem {
            return ActivityItem(
                type = ActivityType.DISCORD_LEAVE,
                reason = "Discord Server verlassen",
                timeStamp = leaveDate,
                fromUser = null,
                affectedUser = null,
            )
        }

        fun fromFiveMCharEvent(fiveMCharacterEvent: FiveMCharacterEvent): ActivityItem {
            val activityType = when (fiveMCharacterEvent.eventType) {
                FiveMCharacterEventType.JOIN -> ActivityType.FIVEM_CHAR_JOIN
                FiveMCharacterEventType.LEAVE -> ActivityType.FIVEM_CHAR_LEAVE
            }

            return ActivityItem(
                type = activityType,
                reason = "Character ID: ${fiveMCharacterEvent.charId} ${fiveMCharacterEvent.eventType.displayName}",
                timeStamp = fiveMCharacterEvent.timestamp,
                fromUser = null,
                affectedUser = null,
            )
        }

        fun fromFiveMUserEvent(fiveMUserEvent: FiveMUserEvent): ActivityItem {
            val activityType = when (fiveMUserEvent.eventType) {
                FiveMUserEventType.JOIN -> ActivityType.FIVEM_EVENT_JOIN
                FiveMUserEventType.LEAVE -> ActivityType.FIVEM_EVENT_LEAVE
            }
            val item =  ActivityItem(
                type = activityType,
                reason = "",
                timeStamp = fiveMUserEvent.timestamp,
                fromUser = null,
                affectedUser = null,
            )
            if (activityType == ActivityType.FIVEM_EVENT_LEAVE) item.reason = "Grund: ${fiveMUserEvent.leaveReason} | Ressource: ${fiveMUserEvent.leaveResource} | Client Drop Reason: ${fiveMUserEvent.leaveClientDropReason}"
            return item
        }


        fun fromUserNote(userNote: UserNote): ActivityItem {
            return ActivityItem(
                type = if (userNote.analyzeNote) ActivityType.USER_ANALYSE_NOTE else ActivityType.USER_NOTE,
                reason = userNote.note,
                timeStamp = userNote.timeStamp,
                fromUser = userNote.fromUser,
                id = userNote.id,
                affectedUser = userNote.affectedUser,
                deleted = userNote.deleted,
            )
        }

        fun fromObservationHistory(h: UserObservationHistory) = ActivityItem(
            type = if (h.analyzeObservation) ActivityType.OBSERVATION_ANALYSE else ActivityType.OBSERVATION,
            reason = h.reason,
            timeStamp = h.timeStamp,
            fromUser = h.fromUser,
            affectedUser = h.affectedUser,
            id = h.id,
            activated = h.activated
        )

        fun fromImmigrationLog(log: ImmigrationLog): ActivityItem = ActivityItem(
            type = ActivityType.IMMIGRATION,
            reason = log.note,
            timeStamp = log.timestamp,
            fromUser = log.performedBy.user,
            affectedUser = log.targetUser,
            charName = log.charName.ifBlank { null },
            charIdentifier = log.charIdentifier.ifBlank { null },
            immigrationSource = log.source,
        )
    }
}
