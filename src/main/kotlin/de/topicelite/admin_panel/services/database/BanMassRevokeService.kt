package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.entities.BanMassRevoke
import de.topicelite.admin_panel.entities.BanMassRevokeItem
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.enums.BanMassRevokeStatus
import de.topicelite.admin_panel.enums.BanSource
import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.BanMassRevokeItemRepository
import de.topicelite.admin_panel.repositories.BanMassRevokeRepository
import de.topicelite.admin_panel.repositories.UserBanRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDateTime

/**
 * Massen-Entbannung (`/bans/mass-unban`): Banns nach Zeitfenster, Quelle und Erkennung sammeln, in
 * einer Vorschau prüfen und gesammelt aufheben, im Panel **und** bei WaveShield.
 * Tiefe: `docs/handbook/sanctions.md#mass-unban`.
 *
 * - **Staff-Banns sind nie wählbar** ([BanSource.massRevocable]); sie stehen nur als „geschützt“
 *   in der Vorschau.
 * - Der Lauf ([MassRevokeRun]) versucht fehlgeschlagene WaveShield-Aufrufe bis zu [MAX_ROUNDS]-mal
 *   im Abstand von [RETRY_DELAY] erneut; offene Aktionen laufen nach einem Panel-Neustart weiter.
 */
@Service
class BanMassRevokeService(
    private val userBanRepository: UserBanRepository,
    private val userBanService: UserBanService,
    private val actionRepository: BanMassRevokeRepository,
    private val itemRepository: BanMassRevokeItemRepository,
    private val userService: UserService,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
    private val templates: DiscordTemplateService,
    private val modules: ModuleService,
    private val systemTexts: SystemTexts,
    transactionManager: PlatformTransactionManager,
) {
    companion object {
        const val MIN_REASON_LENGTH = 10
        val MAX_WINDOW: Duration = Duration.ofDays(7)
        val UNDO_WINDOW: Duration = Duration.ofDays(7)
        const val MAX_ROUNDS = 5
        val RETRY_DELAY: Duration = Duration.ofSeconds(60)
        /** Abstand zwischen zwei WaveShield-Aufrufen — schont FiveM-Hauptthread und WaveShield-Cloud. */
        const val WS_THROTTLE_MS = 250L
        private const val DETECTION_MAX_LENGTH = 120
        private val RESUME_DELAY: Duration = Duration.ofSeconds(30)
        /** Nachzügler: das Fenster reicht etwas über „jetzt“ hinaus, damit gerade eingegangene Banns mitzählen. */
        private val STRAGGLER_LOOKAHEAD: Duration = Duration.ofMinutes(1)

        /** Erste Zeile des Grunds, gekürzt — bei Anti-Cheat-Banns die Erkennung („Invisible Explosion Detected“). */
        fun detectionOf(ban: UserBan): String =
            (ban.reason ?: "").trim().lineSequence().firstOrNull()?.trim()?.take(DETECTION_MAX_LENGTH)?.ifBlank { null } ?: "—"
    }

    private val logger = LoggerFactory.getLogger(BanMassRevokeService::class.java)
    private val tx = TransactionTemplate(transactionManager)
    private val previewer = MassRevokePreviewer(userBanRepository, userBanService, userService)
    private val run = MassRevokeRun(
        tx, actionRepository, itemRepository, userBanService, userService, fiveMApiService, notificationService, modules, systemTexts,
    )

    @PreDestroy
    fun shutdown() { run.shutdown() }

    /** Woher stammt der Ban? Abgeleitet, nicht gespeichert — siehe [BanSource]. */
    fun classify(ban: UserBan, selfUserId: Long?): BanSource = previewer.classify(ban, selfUserId)

    data class Filter(
        val from: LocalDateTime,
        val to: LocalDateTime,
        val sources: Set<BanSource>,
        /** Leer = alle Erkennungen. */
        val detections: Set<String>,
    ) {
        fun validate(): UiMessage? = when {
            !to.isAfter(from) -> UiMessage("mass-unban.error.to-after-from")
            Duration.between(from, to) > MAX_WINDOW -> UiMessage("mass-unban.error.window", MAX_WINDOW.toDays())
            sources.isEmpty() -> UiMessage("mass-unban.error.no-source")
            sources.any { !it.massRevocable } -> UiMessage("mass-unban.error.source-not-allowed")
            else -> null
        }
    }

    /** Hinweis an einer Zeile der Vorschau; [text] übersetzt die Seite (`@panelMessages`). */
    data class Hint(val level: String, val text: UiMessage)

    /** Eine Zeile der Vorschau = eine WaveShield-ID (oder ein einzelner Ban ohne ID). */
    data class Row(
        val key: String,
        val antiCheatId: String?,
        val source: BanSource,
        val detection: String,
        val firstAt: LocalDateTime,
        val bans: List<UserBan>,
        val copies: List<UserBan>,
        val hints: List<Hint>,
    ) {
        val banCount get() = bans.size + copies.size
        val banIds get() = bans.mapNotNull { it.id }
    }

    data class Preview(
        val filter: Filter,
        val rows: List<Row>,
        /** Aktive Staff-Banns im Zeitfenster — werden nie angefasst. */
        val protectedBans: List<UserBan>,
        /** Erkennung → Anzahl aktiver Banns (für die gewählten Quellen, ohne Erkennungsfilter). */
        val detectionCounts: Map<String, Int>,
        /** Zeitpunkt der jüngsten passenden Bann-Meldung — für den Hinweis „Erkennung erst abschalten“. */
        val latestAt: LocalDateTime?,
    ) {
        val playerCount get() = rows.flatMap { r -> (r.bans + r.copies).mapNotNull { it.affectedUser?.id } }.toSet().size
        val banCount get() = rows.sumOf { it.banCount }
        val wsCalls get() = rows.count { it.antiCheatId != null }
    }

    private data class Kick(val activeId: String, val discordId: DiscordId?)

    fun preview(filter: Filter, excludeBanIds: Set<Long> = emptySet()): Preview =
        tx.execute { _ -> previewer.preview(filter, excludeBanIds) }

    /** Problem für die Seite; [ui] übersetzt der Controller, die Meldung ist nur der Schlüssel fürs Log. */
    class MassRevokeException(val ui: UiMessage) : RuntimeException(ui.toString())

    /**
     * Legt die Aktion an und startet sie im Hintergrund. [banIds] werden **gegen eine frisch
     * berechnete Vorschau** geprüft — was nicht (mehr) passt, etwa ein Staff-Ban oder ein
     * inzwischen aufgehobener Ban, wird abgelehnt statt still übernommen.
     *
     * @param confirmCount vom Nutzer eingetippte Anzahl der Panel-Banns
     * @return ID der Aktion
     */
    fun start(filter: Filter, banIds: Set<Long>, reason: String, notifyPlayers: Boolean, confirmCount: String?, by: User): Long {
        filter.validate()?.let { throw MassRevokeException(it) }
        val cleanReason = reason.trim()
        if (cleanReason.length < MIN_REASON_LENGTH) throw MassRevokeException(UiMessage("mass-unban.error.reason-length", MIN_REASON_LENGTH))

        val preview = preview(filter)
        val rows = selectedRows(preview, banIds)
        if (rows.isEmpty()) throw MassRevokeException(UiMessage("mass-unban.error.none-selected"))
        val unknown = banIds - preview.rows.flatMap { it.banIds }.toSet()
        if (unknown.isNotEmpty()) throw MassRevokeException(UiMessage("mass-unban.error.stale", unknown.size))
        val total = rows.sumOf { it.banCount }
        requireConfirmed(confirmCount, total)

        val actionId = tx.execute { _ ->
            val action = actionRepository.save(BanMassRevoke(
                createdBy = by,
                reason = cleanReason,
                filterFrom = filter.from,
                filterTo = filter.to,
                filterSources = filter.sources.joinToString(",") { it.name },
                filterDetections = filter.detections.joinToString("\n"),
                notifyPlayers = notifyPlayers,
            ))
            saveSelection(action, preview, rows, straggler = false)
            action.id!!
        }
        logger.info("Mass unban #{} started by {}: {} bans in {} rows", actionId, by.username, total, rows.size)
        run.submit(actionId)
        return actionId
    }

    private fun selectedRows(preview: Preview, banIds: Set<Long>): List<Row> =
        preview.rows.filter { r -> r.banIds.any { it in banIds } }

    private fun requireConfirmed(confirmCount: String?, total: Int) {
        if (confirmCount?.trim() != total.toString()) throw MassRevokeException(UiMessage("mass-unban.error.confirm", total.toString()))
    }

    /** Abgewählte Zeilen kommen als `skipped` ins Protokoll, damit sie später nicht als „Nachzügler“ auftauchen. */
    private fun saveSelection(action: BanMassRevoke, preview: Preview, rows: List<Row>, straggler: Boolean) {
        saveItems(action, rows, straggler)
        saveItems(action, preview.rows.filter { r -> rows.none { it.key == r.key } }, straggler, skipped = true)
    }

    private fun saveItems(action: BanMassRevoke, rows: List<Row>, straggler: Boolean, skipped: Boolean = false) {
        rows.forEach { r ->
            r.bans.forEach { b ->
                val ws = userBanService.needsAntiCheatUnban(b)
                itemRepository.save(BanMassRevokeItem(
                    action = action, ban = b, straggler = straggler, skipped = skipped,
                    antiCheatId = if (ws) b.antiCheatId else null,
                    wsStatus = if (ws && !skipped) AntiCheatUnbanStatus.PENDING else AntiCheatUnbanStatus.NO_ID,
                ))
            }
            r.copies.forEach { c ->
                itemRepository.save(BanMassRevokeItem(
                    action = action, ban = c, evasionCopy = true, straggler = straggler, skipped = skipped,
                    wsStatus = AntiCheatUnbanStatus.NO_ID,
                ))
            }
        }
    }

    /** Offene Aktionen nach einem Panel-Neustart fortsetzen — oder sobald das Modul wieder an ist. */
    @EventListener(ApplicationReadyEvent::class)
    fun resumeOpen() {
        if (!modules.isEnabled(PanelModules.MASS_UNBAN)) return
        val open = tx.execute { _ ->
            actionRepository.findAll().filter { it.status.isOpen }.mapNotNull { it.id }
        }.orEmpty()
        open.forEach { logger.info("Mass unban #{}: resumed", it); run.submit(it, RESUME_DELAY) }
    }

    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) {
        if (event.key == PanelModules.MASS_UNBAN.key && event.enabled) resumeOpen()
    }

    /** Fehlgeschlagene WaveShield-Aufrufe erneut senden (Knopf auf der Detailseite). */
    fun retryFailed(actionId: Long) {
        val ok = tx.execute { _ ->
            val a = actionRepository.findById(actionId).orElse(null) ?: return@execute false
            if (a.status != BanMassRevokeStatus.DONE_WITH_ERRORS) return@execute false
            a.status = BanMassRevokeStatus.RUNNING
            actionRepository.save(a)
            true
        }
        if (!ok) throw MassRevokeException(UiMessage("mass-unban.error.retry-only-errors"))
        run.restart(actionId)
    }

    /** Banns, die **nach** dem Ausführen hereinkamen und genauso passen (Welle lief weiter). */
    fun stragglers(action: BanMassRevoke): Preview {
        val to = minOf(utcNow().plus(STRAGGLER_LOOKAHEAD), action.filterFrom.plus(MAX_WINDOW))
        val filter = filterOf(action).copy(to = maxOf(to, action.filterTo))
        val already = itemRepository.findBanIdsByActionId(action.id!!).toSet()
        return preview(filter, excludeBanIds = already)
    }

    fun addStragglers(actionId: Long, banIds: Set<Long>, confirmCount: String?): Int {
        val action = getAction(actionId) ?: throw MassRevokeException(UiMessage("mass-unban.error.not-found"))
        if (action.status == BanMassRevokeStatus.UNDONE) throw MassRevokeException(UiMessage("mass-unban.error.action-undone"))
        if (action.status.isOpen) throw MassRevokeException(UiMessage("mass-unban.error.still-running"))
        val preview = stragglers(action)
        val rows = selectedRows(preview, banIds)
        if (rows.isEmpty()) throw MassRevokeException(UiMessage("mass-unban.error.no-stragglers"))
        val total = rows.sumOf { it.banCount }
        requireConfirmed(confirmCount, total)
        tx.executeWithoutResult { _ ->
            val a = actionRepository.findById(actionId).orElseThrow()
            saveSelection(a, preview, rows, straggler = true)
            a.status = BanMassRevokeStatus.RUNNING
            actionRepository.save(a)
        }
        run.restart(actionId)
        return total
    }

    /**
     * Rückgängig: setzt die Panel-Banns wieder aktiv. **WaveShield bleibt frei** — `banPlayer`
     * geht nur für Online-Spieler. Die Panel-Sperre reicht, weil `PlayerConnectService.checkOwnBans`
     * den Connect ablehnt. Wer gerade online ist, wird gekickt.
     */
    fun undo(actionId: Long, by: User, confirmCount: String?): Int {
        val (count, kicks) = tx.execute { _ ->
            val a = actionRepository.findById(actionId).orElse(null) ?: throw MassRevokeException(UiMessage("mass-unban.error.not-found"))
            requireUndoable(a)
            val items = itemRepository.findByActionIdFetched(actionId).filter { it.panelDone && !it.undone }
            requireConfirmed(confirmCount, items.size)
            val kicks = items.mapNotNull { restoreBan(it) }
            a.status = BanMassRevokeStatus.UNDONE
            a.undoneBy = by
            a.undoneAt = utcNow()
            actionRepository.save(a)
            items.size to kicks.distinct()
        }
        kicks.forEach { k ->
            fiveMApiService.postKickPlayer(k.activeId, k.discordId, templates.gameText(GameTextKind.KICK_BAN_RESTORED, mapOf("action.id" to actionId.toString())), by.username)
        }
        logger.info("Mass unban #{} undone by {}: {} bans active again, {} kicked", actionId, by.username, count, kicks.size)
        notificationService.sendMassRevokeSummary(actionId, by, "", "", 0, count, 0, undone = true)
        return count
    }

    private fun requireUndoable(a: BanMassRevoke) {
        if (a.status == BanMassRevokeStatus.UNDONE) throw MassRevokeException(UiMessage("mass-unban.error.already-undone"))
        if (a.status.isOpen) throw MassRevokeException(UiMessage("mass-unban.error.undo-running"))
        if (Duration.between(a.createdAt, utcNow()) > UNDO_WINDOW)
            throw MassRevokeException(UiMessage("mass-unban.error.undo-window", UNDO_WINDOW.toDays()))
    }

    /** Setzt den Ban wieder aktiv; liefert den Kick, wenn der Spieler gerade online ist. */
    private fun restoreBan(item: BanMassRevokeItem): Kick? {
        val ban = item.ban ?: return null
        ban.revoked = false
        ban.revokedBy = null
        ban.revokedDateTime = null
        ban.revokedReason = ""
        userBanRepository.save(ban)
        item.undone = true
        itemRepository.save(item)
        val u = ban.affectedUser
        val active = u?.fiveMUser?.activeId
        return if (u != null && !active.isNullOrEmpty()) Kick(active, DiscordId.orNull(u.discordIdLong)) else null
    }

    fun getAction(id: Long): BanMassRevoke? = tx.execute { _ -> actionRepository.findById(id).orElse(null)?.also { it.createdBy?.username; it.undoneBy?.username } }

    fun recent(limit: Int = 20): List<BanMassRevoke> = tx.execute { _ ->
        actionRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, limit)).onEach { it.createdBy?.username }
    }.orEmpty()

    fun items(actionId: Long): List<BanMassRevokeItem> = tx.execute { _ -> itemRepository.findByActionIdFetched(actionId) }.orEmpty()

    fun filterOf(a: BanMassRevoke) = Filter(
        from = a.filterFrom,
        to = a.filterTo,
        // LinkedHashSet: siehe BanMassRevokeController.buildFilter (SpEL und Kotlins leeres Set)
        sources = a.filterSources.split(",").mapNotNull { s -> BanSource.entries.find { it.name == s.trim() } }.toCollection(LinkedHashSet()),
        detections = a.filterDetections.lines().map { it.trim() }.filter { it.isNotEmpty() }.toCollection(LinkedHashSet()),
    )
}

private val BanMassRevokeStatus.isOpen: Boolean
    get() = this == BanMassRevokeStatus.RUNNING || this == BanMassRevokeStatus.RETRY_WAIT
