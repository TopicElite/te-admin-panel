package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.enums.BanSource
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.UserBanRepository
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Companion.detectionOf
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Filter
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Hint
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Preview
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Row
import java.time.LocalDateTime

/**
 * Vorschau der Massen-Entbannung: Einteilung nach Quelle, eine Zeile je WaveShield-ID mit Kopien und
 * Hinweisen. Kein Bean, der [BanMassRevokeService] baut ihn; läuft in dessen Transaktion.
 */
internal class MassRevokePreviewer(
    private val userBanRepository: UserBanRepository,
    private val userBanService: UserBanService,
    private val userService: UserService,
) {
    private companion object {
        const val IMPORT_SUFFIX = "WaveShield Import"
        const val WS_KEY_PREFIX = "ws:"
    }

    /** Was die Hinweise einer Zeile über die übrigen Banns der betroffenen Spieler wissen müssen. */
    private class PlayerHistory(
        val earlierAntiCheatBans: Map<Long, Long>,
        val activeStaffBans: Map<Long?, List<UserBan>>,
    )

    /** Die erste passende Regel gewinnt (in der Reihenfolge der Zweige im `when`). */
    fun classify(ban: UserBan, selfUserId: Long?): BanSource {
        val reason = (ban.reason ?: "").trim()
        return when {
            ban.copiedFromBan != null -> BanSource.EVASION_COPY
            ban.securityBan -> BanSource.SECURITY
            !ban.txAdminId.isNullOrBlank() -> BanSource.TXADMIN
            reason.endsWith(IMPORT_SUFFIX) -> BanSource.IMPORT
            selfUserId != null && ban.fromUser?.id == selfUserId && reason.endsWith(UserBanService.ANTI_CHEAT_REASON_SUFFIX) -> BanSource.ANTICHEAT
            else -> BanSource.STAFF
        }
    }

    fun preview(filter: Filter, excludeBanIds: Set<Long>): Preview {
        val selfId = userService.checkAndGetSelfUser()?.id
        val bySource = userBanRepository.findInWindow(filter.from, filter.to).filter { !it.revoked }.groupBy { classify(it, selfId) }
        val sourceBans = filter.sources.flatMap { bySource[it].orEmpty() }
        val candidates = sourceBans
            .filter { filter.detections.isEmpty() || detectionOf(it) in filter.detections }
            .filter { it.id !in excludeBanIds }
        val history = playerHistory(candidates, filter.from, selfId)
        val rows = candidates
            .groupBy { rowKey(it) }
            .map { (key, bans) -> buildRow(key, bans, selfId, excludeBanIds, history) }
            .sortedBy { it.firstAt }

        return Preview(
            filter = filter,
            rows = rows,
            protectedBans = bySource[BanSource.STAFF].orEmpty(),
            detectionCounts = countDetections(sourceBans),
            latestAt = sourceBans.maxOfOrNull { it.timeStamp },
        )
    }

    private fun countDetections(bans: List<UserBan>): Map<String, Int> =
        bans.groupingBy { detectionOf(it) }.eachCount()
            .entries.sortedByDescending { it.value }.associate { it.key to it.value }

    private fun rowKey(ban: UserBan): String =
        if (userBanService.needsAntiCheatUnban(ban)) "$WS_KEY_PREFIX${ban.antiCheatId}" else "ban:${ban.id}"

    private fun playerHistory(candidates: List<UserBan>, windowFrom: LocalDateTime, selfId: Long?): PlayerHistory {
        val userIds = candidates.mapNotNull { it.affectedUser?.id }.toSet()
        if (userIds.isEmpty()) return PlayerHistory(emptyMap(), emptyMap())
        val earliest = candidates.minOfOrNull { it.timeStamp } ?: windowFrom
        val earlierAc = userBanRepository.countEarlierAntiCheatBans(userIds, earliest)
            .associate { (it[0] as Number).toLong() to (it[1] as Number).toLong() }
        val staffActiveByUser = userBanRepository.findActiveByUserIds(userIds)
            .filter { classify(it, selfId) == BanSource.STAFF }
            .groupBy { it.affectedUser?.id }
        return PlayerHistory(earlierAc, staffActiveByUser)
    }

    private fun buildRow(key: String, bans: List<UserBan>, selfId: Long?, excludeBanIds: Set<Long>, history: PlayerHistory): Row {
        val first = bans.minBy { it.timeStamp }
        val copies = bans.flatMap { userBanService.findAllCopies(it) }.filter { !it.revoked && it.id !in excludeBanIds }
        val hasWsId = key.startsWith(WS_KEY_PREFIX)
        return Row(
            key = key,
            antiCheatId = if (hasWsId) first.antiCheatId else null,
            source = classify(first, selfId),
            detection = detectionOf(first),
            firstAt = first.timeStamp,
            bans = bans.sortedBy { it.timeStamp },
            copies = copies,
            hints = hintsFor(bans, copies, hasWsId, history),
        )
    }

    private fun hintsFor(bans: List<UserBan>, copies: List<UserBan>, hasWsId: Boolean, history: PlayerHistory): List<Hint> = buildList {
        val users = (bans + copies).mapNotNull { it.affectedUser }.distinctBy { it.id }
        if (bans.size > 1) add(Hint("info", UiMessage("mass-unban.hint.shared-id", bans.size)))
        if (copies.isNotEmpty()) add(Hint("info", UiMessage("mass-unban.hint.copies", copies.size)))
        if (!hasWsId) add(Hint("warn", UiMessage("mass-unban.hint.no-ws-id")))
        users.forEach { u ->
            val n = history.earlierAntiCheatBans[u.id] ?: 0
            if (n > 0) add(Hint("warn", UiMessage("mass-unban.hint.earlier", u.username, n)))
            history.activeStaffBans[u.id]?.let { s ->
                add(Hint("bad", UiMessage("mass-unban.hint.staff-ban", u.username, s.joinToString { "${it.id}" })))
            }
        }
    }
}
