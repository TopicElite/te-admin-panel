package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.entities.PlaneDeployTicket
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.repositories.PlaneDeployTicketRepository
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Status-Rückmeldung der Deploy-Anfragen an ihre Plane-Tickets (Zuordnung der Schritte: `docs/integrations.md` →
 * "Mappings", Deploy feedback). Einen von Hand geänderten Status überschreibt das Panel nie, außer beim
 * Verknüpfen selbst.
 *
 * Alle Plane-Aufrufe laufen nacheinander auf einem eigenen Thread, damit das Formular nicht auf
 * Plane wartet und Ereignisse zu einem Ticket in ihrer Reihenfolge ankommen.
 */
@BelongsToModule("plane")
@Service
class PlaneDeploySyncService(
    private val planeConfig: PlaneConfig,
    private val planeApiService: PlaneDeployClient,
    private val deployRequestRepository: DeployRequestRepository,
    private val ticketRepository: PlaneDeployTicketRepository,
    private val txAdminService: TxAdminService,
    private val bot: BotTexts,
) {
    private val logger = LoggerFactory.getLogger(PlaneDeploySyncService::class.java)
    private val zone = SystemTime.UTC
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dateTimeFormat = DateTimeFormatter.ofPattern("dd.MM. HH:mm")

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "plane-deploy-sync").apply { isDaemon = true }
    }

    internal var runner: (Runnable) -> Unit = { executor.execute(it) }
    internal var now: () -> Instant = { Instant.now() }

    private val states get() = planeConfig.deployStates

    companion object {
        val KEY_PATTERN = Regex("^[A-Z][A-Z0-9]{1,19}-\\d{1,6}$")
        const val MAX_TICKETS = 10
        const val MANUAL_PREFIX = "manual:"
        private const val CHECK_INTERVAL_MS = 5 * 60 * 1000L
        private const val FIRST_CHECK_DELAY_MS = 2 * 60 * 1000L
        private const val CHANGELOG_EXCERPT_MAX = 200
        private val OPEN = setOf(DeployRequestStatus.PENDING, DeployRequestStatus.TRANSFERRING, DeployRequestStatus.TRANSFER_FAILED)
        private val DONE = setOf(DeployRequestStatus.DEPLOYED, DeployRequestStatus.PUBLISHED)

        fun parseKeys(raw: String?): MutableSet<String> =
            (raw ?: "").split(',', ' ', '\n', ';')
                .map { it.trim().uppercase() }
                .filter { KEY_PATTERN.matches(it) }
                .distinct()
                .take(MAX_TICKETS)
                .toMutableSet()
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdown()
    }

    fun enabled(): Boolean = planeConfig.apiReady()

    fun onCreated(request: DeployRequest) {
        val id = request.id ?: return
        val keys = request.planeTickets.toSet()
        if (keys.isEmpty()) return
        submit {
            keys.forEach { key ->
                apply(key, states.deployOpen, bot.get("bot.plane.deploy.created", id.toString(), excerpt(request)), force = true)
            }
        }
    }

    fun onEdited(request: DeployRequest, before: Set<String>) {
        val id = request.id ?: return
        val now = request.planeTickets.toSet()
        val added = now - before
        val removed = before - now
        if (added.isEmpty() && removed.isEmpty()) return
        submit {
            added.forEach { key -> linkedLater(key, request) }
            removed.forEach { key -> detached(key, id, bot.get("bot.plane.deploy.detached", id.toString())) }
        }
    }

    /** Die Anfrage ist zu diesem Zeitpunkt schon gelöscht, deshalb kommen ID und Tickets einzeln. */
    fun onWithdrawn(requestId: Long, keys: Set<String>) {
        if (keys.isEmpty()) return
        submit {
            keys.forEach { key -> detached(key, requestId, bot.get("bot.plane.deploy.withdrawn", requestId.toString())) }
        }
    }

    fun onDeployed(requestId: Long) {
        submit {
            val request = deployRequestRepository.findById(requestId).orElse(null) ?: return@submit
            request.planeTickets.forEach { key ->
                val others = linked(key).filter { it.id != requestId && it.status in OPEN }
                if (others.isEmpty()) {
                    apply(key, states.deployed, bot.get("bot.plane.deploy.transferred", requestId.toString()))
                } else {
                    apply(key, states.deployOpen, bot.get("bot.plane.deploy.transferred-open", requestId.toString(), others.joinToString { "#${it.id}" }))
                }
            }
        }
    }

    fun onRolledBack(requestId: Long) {
        submit {
            val request = deployRequestRepository.findById(requestId).orElse(null) ?: return@submit
            if (request.planeTickets.isEmpty()) return@submit
            val wentLive = request.liveAt != null || restartedAfter(request)
            request.planeTickets.forEach { key ->
                if (wentLive) {
                    apply(key, states.testing, bot.get("bot.plane.deploy.rolled-back-live", requestId.toString()))
                } else {
                    apply(key, states.testDone, bot.get("bot.plane.deploy.rolled-back-before", requestId.toString()))
                }
            }
        }
    }

    @Scheduled(fixedDelay = CHECK_INTERVAL_MS, initialDelay = FIRST_CHECK_DELAY_MS)
    fun scheduledCheck() {
        if (!enabled()) return
        submit { checkRestart() }
    }

    internal fun checkRestart() {
        val waiting = deployRequestRepository.findWaitingForRestart(DONE)
        val tracked = listOfNotNull(states.deployOpen, states.deployed)
        val candidates = if (tracked.isEmpty()) emptyList() else ticketRepository.findByLastStateIn(tracked)
        if (waiting.isEmpty() && candidates.isEmpty()) return
        markLive(waiting)
        candidates.forEach(::promote)
    }

    /** Setzt `live_at` für übertragene Anfragen, deren Zielserver seitdem neu gestartet ist. */
    private fun markLive(waiting: List<DeployRequest>) {
        waiting.groupBy { it.targetServer }.forEach { (target, requests) ->
            val startedAt = target?.let(::startedAt)
            if (startedAt == null) {
                logger.info("Plane feedback: txAdmin of {} reports no uptime, restart check is waiting", target?.name)
                return@forEach
            }
            val started = LocalDateTime.ofInstant(startedAt, zone)
            requests.filter { it.deployedAt!!.isBefore(started) }.forEach { r ->
                r.liveAt = started
                deployRequestRepository.save(r)
                logger.info("Deploy request {} is live since the restart at {}", r.id, started)
            }
        }
    }

    /** Live, wenn alle Anfragen des Tickets live sind; holt ein verpasstes „Deployed“ nach. */
    private fun promote(ticket: PlaneDeployTicket) {
        val active = linked(ticket.ticketKey).filter { it.status in OPEN || it.status in DONE }
        if (active.isEmpty() || active.any { it.status in OPEN }) return
        if (active.all { it.liveAt != null }) {
            val liveSince = active.mapNotNull { it.liveAt }.max().atZone(zone).withZoneSameInstant(SystemTime.zone())
            apply(ticket.ticketKey, states.live, bot.get("bot.plane.deploy.live", liveSince.format(timeFormat), liveSince.format(dateTimeFormat)))
        } else if (states.deployOpen != null && ticket.lastState == states.deployOpen) {
            apply(ticket.ticketKey, states.deployed, bot.get("bot.plane.deploy.deployed-all", active.joinToString { "#${it.id}" }))
        }
    }

    private fun restartedAfter(request: DeployRequest): Boolean {
        val deployedAt = request.deployedAt ?: return false
        val startedAt = request.targetServer?.let(::startedAt) ?: return false
        return deployedAt.isBefore(LocalDateTime.ofInstant(startedAt, zone))
    }

    private fun startedAt(server: GameServer): Instant? = runCatching { txAdminService.serverStartedAt(server) }.getOrNull()

    private fun linkedLater(key: String, request: DeployRequest) {
        val id = request.id ?: return
        val text = bot.get("bot.plane.deploy.linked", id.toString(), excerpt(request))
        when (request.status) {
            in OPEN -> apply(key, states.deployOpen, text, force = true)
            in DONE -> {
                val active = linked(key).filter { it.status in OPEN || it.status in DONE }
                val target = when {
                    active.any { it.status in OPEN } -> states.deployOpen
                    active.all { it.liveAt != null } -> states.live
                    else -> states.deployed
                }
                apply(key, target, bot.get("bot.plane.deploy.linked-done", text), force = true)
            }
            else -> Unit
        }
    }

    private fun detached(key: String, requestId: Long, reason: String) {
        val others = linked(key).filter { it.id != requestId && (it.status in OPEN || it.status in DONE) }
        when {
            others.isEmpty() -> apply(key, states.testDone, "$reason.")
            others.any { it.status in OPEN } -> apply(key, states.deployOpen, bot.get("bot.plane.deploy.detached-open", reason, others.filter { it.status in OPEN }.joinToString { "#${it.id}" }))
            else -> apply(
                key,
                if (others.all { it.liveAt != null }) states.live else states.deployed,
                bot.get("bot.plane.deploy.detached-done", reason, others.joinToString { "#${it.id}" }),
            )
        }
    }

    private fun linked(key: String): List<DeployRequest> = deployRequestRepository.findByPlaneTicket(key)

    private fun excerpt(request: DeployRequest): String = ChangelogLines.inline(request.changelogMessage).take(CHANGELOG_EXCERPT_MAX)

    private fun submit(task: () -> Unit) {
        if (!enabled()) return
        runner(Runnable {
            try {
                task()
            } catch (e: Exception) {
                logger.warn("Plane feedback failed: {}", e.message, e)
            }
        })
    }

    private fun ticket(key: String): PlaneDeployTicket? {
        ticketRepository.findByTicketKey(key)?.let { return it }
        val issue = planeApiService.findIssueByKey(key) ?: run {
            logger.warn("Plane ticket {} does not exist, no feedback", key)
            return null
        }
        return ticketRepository.save(PlaneDeployTicket(ticketKey = key, projectId = issue.project, issueId = issue.id))
    }

    /**
     * Setzt [target] samt Kommentar. Ohne [force] nur, wenn der Status noch auf dem vom Panel
     * zuletzt gesetzten steht. Ein Ticket in der Gruppe „cancelled“ bleibt immer, wie es ist.
     * Ist dem Schritt kein Status zugeordnet ([target] `null`), schreibt das Panel nur den Kommentar.
     */
    internal fun apply(key: String, target: String?, text: String, force: Boolean = false) {
        val ticket = ticket(key) ?: return
        if (target == null) {
            comment(ticket, text)
            return
        }
        val issue = planeApiService.getIssue(ticket.projectId, ticket.issueId) ?: return
        val stateList = planeApiService.projectStates(ticket.projectId)
        val current = stateList.firstOrNull { it.id == issue.state }
        val currentName = current?.name.orEmpty()

        val manuallyChanged = !force && ticket.lastState != null && !currentName.equals(ticket.lastState, ignoreCase = true)
        val cancelled = current?.group == PlaneApiService.CANCELLED_GROUP
        if (manuallyChanged || cancelled) {
            keepState(ticket, key, currentName, target, text, cancelled)
            return
        }

        if (!currentName.equals(target, ignoreCase = true)) {
            val targetId = stateList.firstOrNull { it.name.equals(target, ignoreCase = true) }?.id ?: run {
                logger.warn("State '{}' missing in the Plane project of {}, comment only", target, key)
                comment(ticket, text)
                return
            }
            planeApiService.setIssueState(ticket.projectId, ticket.issueId, targetId)
        }
        remember(ticket, target)
        comment(ticket, text)
        logger.info("Plane ticket {} set to '{}'", key, target)
    }

    /** `manual:<Status>` nimmt das Ticket aus dem Job, der sonst alle 5 Minuten denselben Kommentar schriebe. */
    private fun keepState(ticket: PlaneDeployTicket, key: String, currentName: String, target: String, text: String, cancelled: Boolean) {
        logger.info("Plane ticket {} is at '{}', Panel does not set '{}'", key, currentName, target)
        remember(ticket, MANUAL_PREFIX + currentName)
        val why = bot.get(if (cancelled) "bot.plane.deploy.keep-state.cancelled" else "bot.plane.deploy.keep-state.manual")
        planeApiService.addComment(
            ticket.projectId, ticket.issueId,
            bot.get("bot.plane.deploy.keep-state", escape(text), escape(currentName), why),
        )
    }

    private fun remember(ticket: PlaneDeployTicket, state: String) {
        ticket.lastState = state
        ticket.lastStateAt = LocalDateTime.ofInstant(now(), zone)
        ticketRepository.save(ticket)
    }

    private fun comment(ticket: PlaneDeployTicket, text: String) {
        planeApiService.addComment(ticket.projectId, ticket.issueId, "<p>${escape(text)}</p>")
    }

    private fun escape(s: String): String = PlaneHtml.escapeWithQuotes(s)
}
