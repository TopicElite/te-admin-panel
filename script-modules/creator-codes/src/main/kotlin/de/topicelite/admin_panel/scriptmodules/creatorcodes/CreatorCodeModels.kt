package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.i18n.UiMessage
import java.time.LocalDateTime

/** Result of a change; [message] is translated by the controller in the language of the request (flash attribute). */
data class CreatorCodeResult(val success: Boolean, val message: UiMessage)

/** Which tables of `te_creatorcode` exist on the connected server. */
data class CreatorCodeTables(val present: Set<String>) {
    /** Codes and redemptions. */
    val codes: Boolean get() = CODES in present && REDEEMED in present && PENDING in present
    /** Rewards per tier; only from version 2.0.0 of the resource (it creates the table on start). */
    val rewards: Boolean get() = REWARDS in present

    companion object {
        const val CODES = "te_creatorcode_codes"
        const val REDEEMED = "te_creatorcode_redemptions"
        const val PENDING = "te_creatorcode_pending"
        const val REWARDS = "te_creatorcode_rewards"
        val ALL = listOf(CODES, REDEEMED, PENDING, REWARDS)
    }
}

/** A row of `te_creatorcode_codes`. [discordId] = plain Discord ID (without `discord:`). */
data class CreatorCode(
    val id: Int,
    val code: String,
    val twitchName: String,
    val discordId: String,
    val tier: Int,
    /** Counter of the resource. The stats count `te_creatorcode_redemptions` instead, see [CreatorCodeStats]. */
    val redeemCount: Int,
)

/** A redemption from `te_creatorcode_redemptions` with the resolved character name. */
data class CreatorCodeRedemption(
    val identifier: String,
    val charName: String?,
    val code: String,
    val redeemedAt: LocalDateTime?,
)

/** Pending creator rewards from `te_creatorcode_pending` (per `reward_type`). */
data class CreatorCodePending(val type: String, val count: Int, val amount: Long, val label: UiMessage)

/** Stats of a code (streamer page). */
data class CreatorCodeStats(
    val total: Long,
    val inWeek: Long,
    val last30Days: Long,
    val firstAt: LocalDateTime?,
    val lastAt: LocalDateTime?,
    val recent: List<CreatorCodeRedemption>,
    val pending: List<CreatorCodePending>,
)

/** Redemptions per code, also for codes no longer in `te_creatorcode_codes`. */
data class CreatorCodeUsage(
    val code: String,
    val total: Long,
    val last30Days: Long,
    val firstAt: LocalDateTime?,
    val lastAt: LocalDateTime?,
)

/** A row of `te_creatorcode_rewards`. */
data class CreatorCodeReward(
    val id: Int,
    val tier: Int,
    /** `player` (redeemer) or `creator`. */
    val recipient: String,
    /** `item`, `vehicle` or `coins`. */
    val kind: String,
    val name: String?,
    val amount: Int,
    val sort: Int,
    val updatedBy: String?,
    val updatedAt: LocalDateTime?,
) {
    /** Message key of the kind (`creator-codes.kind.<kind>`). */
    val kindKey: String get() = CreatorCodeRewardKinds.kindKey(kind)
}

object CreatorCodeRewardKinds {
    /** Recipients in the order of the page; names on screen: `creator-codes.recipient.<key>`. */
    val RECIPIENTS = listOf("player", "creator")
    /** Kinds in the order of the page; names on screen: `creator-codes.kind.<key>`. */
    val KINDS = listOf("item", "vehicle", "coins")
    fun kindKey(kind: String): String = when (kind) {
        "item" -> "creator-codes.kind.item"
        "vehicle" -> "creator-codes.kind.vehicle"
        "coins" -> "creator-codes.kind.coins"
        else -> "creator-codes.kind.unknown"
    }
    fun recipientKey(recipient: String): String = when (recipient) {
        "player" -> "creator-codes.recipient.player"
        else -> "creator-codes.recipient.creator"
    }
}
