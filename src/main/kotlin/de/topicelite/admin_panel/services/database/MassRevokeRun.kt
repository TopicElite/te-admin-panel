package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.entities.BanMassRevokeItem
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.enums.BanMassRevokeStatus
import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.repositories.BanMassRevokeItemRepository
import de.topicelite.admin_panel.repositories.BanMassRevokeRepository
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Companion.MAX_ROUNDS
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Companion.RETRY_DELAY
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Companion.WS_THROTTLE_MS
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Der Hintergrund-Lauf einer Massen-Entbannung auf **einem** eigenen Thread (`ban-mass-revoke`):
 * erst alle Panel-Sperren, dann WaveShield je ID genau einmal, gedrosselt. Kein Bean, der
 * [BanMassRevokeService] baut ihn. Transaktionen per [TransactionTemplate], weil alles außerhalb
 * eines Requests läuft.
 */
internal class MassRevokeRun(
    private val tx: TransactionTemplate,
    private val actionRepository: BanMassRevokeRepository,
    private val itemRepository: BanMassRevokeItemRepository,
    private val userBanService: UserBanService,
    private val userService: UserService,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
    private val modules: ModuleService,
    private val systemTexts: SystemTexts,
) {
    private val logger = LoggerFactory.getLogger(BanMassRevokeService::class.java)
    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ban-mass-revoke").apply { isDaemon = true } }
    /** Runden je Aktion, nur im Speicher: nach einem Neustart beginnt die Zählung neu. */
    private val rounds = ConcurrentHashMap<Long, Int>()

    private data class Head(val status: BanMassRevokeStatus, val by: User?, val reason: String)

    private data class Announcement(
        val summary: Boolean, val by: User?, val reason: String, val detections: String, val notify: Boolean,
        val players: Int, val bans: Int, val failed: Int, val notifyIds: List<Long>,
    )

    fun shutdown() { worker.shutdownNow() }

    fun submit(actionId: Long, delay: Duration = Duration.ZERO) {
        worker.schedule({
            try { process(actionId) } catch (e: Exception) { logger.error("Mass unban #{}: run aborted", actionId, e) }
        }, delay.toMillis(), TimeUnit.MILLISECONDS)
    }

    /** Neuer Lauf mit frischem Rundenzähler (erneut senden, Nachzügler). */
    fun restart(actionId: Long) {
        rounds.remove(actionId)
        submit(actionId)
    }

    private fun process(actionId: Long) {
        // Modul aus: Der Lauf ruht mit seinem Status, resumeOpen setzt ihn beim Einschalten fort.
        if (!modules.isEnabled(PanelModules.MASS_UNBAN)) return
        val head = loadHead(actionId) ?: return
        if (head.status == BanMassRevokeStatus.UNDONE || head.status == BanMassRevokeStatus.DONE) return
        // Read by everyone alike (player file, WaveShield): in the system language, like imported sanction reasons
        val revokeReason = systemTexts.get(UiMessage("mass-unban.revoke-reason", actionId.toString(), head.reason))
        val revoker = head.by ?: userService.checkAndGetSelfUser() ?: return

        revokePanelBans(actionId, revoker, revokeReason)
        unbanAtWaveShield(actionId, revokeReason)
        finishOrRetry(actionId)
    }

    private fun loadHead(actionId: Long): Head? = tx.execute { _ ->
        actionRepository.findById(actionId).orElse(null)?.let { Head(it.status, it.createdBy, it.reason) }
    }

    /** Jede Sperre in ihrer eigenen Transaktion, damit ein Fehler nicht alles zurückrollt. */
    private fun revokePanelBans(actionId: Long, revoker: User, revokeReason: String) {
        val itemIds = tx.execute { _ ->
            itemRepository.findByActionIdFetched(actionId).filter { !it.panelDone && !it.undone && !it.skipped }.mapNotNull { it.id }
        }.orEmpty()
        itemIds.forEach { itemId ->
            tx.executeWithoutResult { _ ->
                val item = itemRepository.findById(itemId).orElse(null) ?: return@executeWithoutResult
                val ban = item.ban ?: return@executeWithoutResult
                // Inzwischen von Hand aufgehoben? Dann nicht überschreiben, WaveShield aber trotzdem senden.
                if (!ban.revoked) userBanService.revokePanelOnly(ban, revoker, revokeReason)
                item.panelDone = true
                itemRepository.save(item)
            }
        }
    }

    private fun unbanAtWaveShield(actionId: Long, revokeReason: String) {
        pendingAntiCheatIds(actionId).forEach { wsId ->
            val result = fiveMApiService.postAntiCheatUnban(wsId, revokeReason)
            tx.executeWithoutResult { _ ->
                itemRepository.findByActionIdFetched(actionId).filter { it.antiCheatId == wsId && !it.undone }.forEach { item ->
                    item.wsStatus = result.status
                    item.wsError = result.error?.take(UserBanService.ANTI_CHEAT_ERROR_MAX_LENGTH)
                    item.attempts += 1
                    itemRepository.save(item)
                    item.ban?.let { userBanService.applyAntiCheatUnban(it, result) }
                }
            }
            Thread.sleep(WS_THROTTLE_MS)
        }
    }

    private fun pendingAntiCheatIds(actionId: Long): List<String> = tx.execute { _ ->
        itemRepository.findByActionIdFetched(actionId)
            .filter { !it.undone && it.antiCheatId != null && it.wsStatus.awaitsWaveShield() }
            .mapNotNull { it.antiCheatId }.distinct()
    }.orEmpty()

    private fun AntiCheatUnbanStatus?.awaitsWaveShield() =
        this == AntiCheatUnbanStatus.PENDING || this == AntiCheatUnbanStatus.FAILED

    private fun finishOrRetry(actionId: Long) {
        val round = rounds.merge(actionId, 1) { a, b -> a + b } ?: 1
        val failed = tx.execute { _ ->
            itemRepository.findByActionIdFetched(actionId).count { !it.undone && it.wsStatus == AntiCheatUnbanStatus.FAILED }
        }
        if (failed > 0 && round < MAX_ROUNDS) {
            setStatus(actionId, BanMassRevokeStatus.RETRY_WAIT)
            logger.warn("Mass unban #{}: {} WaveShield calls failed, attempt {}/{} in {} s", actionId, failed, round + 1, MAX_ROUNDS, RETRY_DELAY.seconds)
            submit(actionId, RETRY_DELAY)
            return
        }
        rounds.remove(actionId)
        setStatus(actionId, if (failed > 0) BanMassRevokeStatus.DONE_WITH_ERRORS else BanMassRevokeStatus.DONE, finished = true)
        logger.info("Mass unban #{} finished, {} errors", actionId, failed)
        announce(actionId)
    }

    private fun setStatus(actionId: Long, status: BanMassRevokeStatus, finished: Boolean = false) {
        tx.executeWithoutResult { _ ->
            val a = actionRepository.findById(actionId).orElse(null) ?: return@executeWithoutResult
            if (a.status == BanMassRevokeStatus.UNDONE) return@executeWithoutResult
            a.status = status
            if (finished) a.finishedAt = utcNow()
            actionRepository.save(a)
        }
    }

    /**
     * Sammel-Post einmal je Aktion, Spieler-Nachricht je Spieler einmal, sobald er auch bei WaveShield
     * frei ist (also auch nach einer erfolgreichen Wiederholung oder für Nachzügler).
     */
    private fun announce(actionId: Long) {
        val info = collectAnnouncement(actionId) ?: return
        if (info.summary)
            notificationService.sendMassRevokeSummary(actionId, info.by, info.reason, info.detections, info.players, info.bans, info.failed)
        if (info.notify) notifyPlayers(actionId, info)
    }

    private fun collectAnnouncement(actionId: Long): Announcement? = tx.execute { _ ->
        val a = actionRepository.findById(actionId).orElse(null) ?: return@execute null
        val summary = !a.announced
        a.announced = true
        actionRepository.save(a)
        val items = itemRepository.findByActionIdFetched(actionId).filter { !it.undone && !it.skipped }
        val failedUsers = items.filter { it.wsStatus == AntiCheatUnbanStatus.FAILED }.mapNotNull { it.ban?.affectedUser?.id }.toSet()
        val users = items.mapNotNull { it.ban?.affectedUser }.distinctBy { it.id }
        val toNotify = markNotified(items, failedUsers)
        Announcement(
            summary = summary, by = a.createdBy, reason = a.reason,
            detections = a.filterDetections.lines().filter { it.isNotBlank() }.joinToString(", "),
            notify = a.notifyPlayers, players = users.size, bans = items.size, failed = failedUsers.size,
            notifyIds = toNotify.mapNotNull { it.ban?.affectedUser?.discordIdLong }.distinct(),
        )
    }

    /** Wer bei WaveShield noch gebannt ist, bekommt (noch) keine „du bist frei“-Nachricht. */
    private fun markNotified(items: List<BanMassRevokeItem>, failedUsers: Set<Long>): List<BanMassRevokeItem> {
        val toNotify = items.filter { !it.notified && it.ban?.affectedUser?.id !in failedUsers }
        toNotify.forEach { it.notified = true; itemRepository.save(it) }
        return toNotify
    }

    private fun notifyPlayers(actionId: Long, info: Announcement) {
        info.notifyIds.mapNotNull { DiscordId.orNull(it) }.forEach { discordId ->
            runCatching {
                notificationService.sendSanctionInformationToUser(
                    discordId,
                    DiscordMessageKind.NOTICE_UNBAN,
                    mapOf("reason" to info.reason),
                    withAppeal = false,
                )
            }.onFailure { logger.warn("Mass unban #{}: message to {} failed: {}", actionId, discordId, it.message) }
        }
    }
}
