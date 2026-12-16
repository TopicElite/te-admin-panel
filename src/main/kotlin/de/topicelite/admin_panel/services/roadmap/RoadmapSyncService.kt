package de.topicelite.admin_panel.services.roadmap

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.configs.RoadmapConfig
import de.topicelite.admin_panel.entities.RoadmapItem
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.RoadmapItemRepository
import de.topicelite.admin_panel.services.plane.PlaneApiService
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Hält `roadmap_item` mit Plane abgeglichen: nächtlich voll, bei Webhook-Ereignissen je Ticket,
 * dazu der Knopf „Mit Plane abgleichen“ auf `/roadmap`.
 *
 * Kandidaten sind alle Tickets mit einem Label aus `roadmap.candidate-labels`, in allen
 * Projekten. Schon vorhandene Punkte werden immer nachgezogen, auch wenn das Label fehlt.
 * Der Bereich kommt aus dem Plane-Modul, dessen Name in `roadmap.areas` steht.
 *
 * Statuswechsel übernimmt [RoadmapService.applyPlaneState]: der Status des Deploy-Schritts „Live“ heißt erschienen. Wechselt
 * dabei ein freigeschalteter Punkt den Abschnitt, schreibt [scheduleAutoPublish] den Roadmap-Post neu.
 *
 * ⚠️ Plane begrenzt Anfragen je API-Key auf etwa 60 pro Minute (Antwort `RATE_LIMIT_EXCEEDED`).
 * Ein Vollabgleich braucht rund 50, deshalb laufen alle Aufrufe mit Abstand ([paced]) auf einem Thread.
 */
@BelongsToModule("changelog")
@Service
class RoadmapSyncService(
    private val planeConfig: PlaneConfig,
    private val roadmapConfig: RoadmapConfig,
    private val planeApiService: PlaneApiService,
    private val repository: RoadmapItemRepository,
    private val roadmapService: RoadmapService,
    private val publishService: RoadmapPublishService,
    private val discordGateway: DiscordGateway,
) {
    private val logger = LoggerFactory.getLogger(RoadmapSyncService::class.java)

    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "roadmap-sync").apply { isDaemon = true }
    }

    companion object {
        const val CALL_GAP_MS = 1_200L
        const val WEBHOOK_DELAY_S = 20L
        const val MODULE_CACHE_MS = 10 * 60 * 1000L
        private const val RATE_LIMIT_RETRIES = 3
        private const val RATE_LIMIT_WAIT_MS = 30_000L
        private const val TITLE_MAX = 255
        private const val LABELS_MAX = 1000
        private const val COMPLETED_GROUP = "completed"
        private val MODULE_FIELDS = setOf("module_ids", "modules", "module")
    }

    /** Was ein Abgleich an einem Punkt aus Plane übernimmt. */
    private class PlaneIssue(
        val projectId: String,
        val issueId: String,
        val title: String,
        val state: PlaneApiService.StateEntry?,
        val labelNames: List<String>,
        val area: String?,
        val candidate: Boolean,
    )

    private class SyncCounts {
        var created = 0
        var updated = 0
        val seen = mutableSetOf<String>()
        val okProjects = mutableSetOf<String>()
        val failed = mutableListOf<String>()
    }

    data class SyncResult(val updated: Int, val created: Int, val missing: Int, val failedProjects: List<String>, val at: LocalDateTime)

    @Volatile var lastResult: SyncResult? = null
    @Volatile var running: Boolean = false

    private var lastCallAt = 0L
    private val pendingIssues = ConcurrentHashMap.newKeySet<String>()
    private val projectIdentifiers = ConcurrentHashMap<String, String>()
    private data class AreaMap(val byIssue: Map<String, String>, val at: Long)
    private val areaCache = ConcurrentHashMap<String, AreaMap>()
    /** Projekte, in denen der Bot nicht Mitglied ist (403). Webhooks dazu fallen weg. */
    private val forbiddenProjects = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var autoPublishTask: ScheduledFuture<*>? = null
    @Volatile var lastAutoPublishError: UiMessage? = null

    fun enabled(): Boolean = planeConfig.apiReady()

    @PreDestroy
    fun shutdown() {
        executor.shutdownNow()
    }

    @Scheduled(cron = "0 40 3 * * *")
    fun nightly() {
        requestFullSync()
    }

    fun requestFullSync(): Boolean {
        if (!enabled() || running) return false
        running = true
        executor.execute {
            try {
                lastResult = fullSync()
                logger.info("Roadmap sync finished: {}", lastResult)
            } catch (e: Exception) {
                logger.warn("Roadmap sync failed: {}", e.message, e)
            } finally {
                running = false
            }
        }
        return true
    }

    /** Aus dem Plane-Webhook. Mehrere Ereignisse zum selben Ticket innerhalb von 20 s werden zusammengefasst. */
    fun onWebhook(event: String, action: String, data: Map<String, Any?>?, field: String?) {
        if (!enabled() || event != "issue") return
        val issueId = data?.get("id") as? String ?: return
        val projectId = (data["project"] ?: data["project_id"]) as? String
        if (action == "deleted") {
            executor.execute { markDeleted(issueId) }
            return
        }
        if (projectId != null && projectId in forbiddenProjects) return
        if (field != null && field in MODULE_FIELDS) projectId?.let { areaCache.remove(it) }
        val key = "${projectId.orEmpty()}|$issueId"
        if (!pendingIssues.add(key)) return
        executor.schedule({
            pendingIssues.remove(key)
            try {
                refreshIssue(projectId, issueId)
            } catch (e: HttpClientErrorException.Forbidden) {
                projectId?.let { forbiddenProjects += it }
                logger.info("Roadmap: no access to the project of ticket {}, its webhooks are skipped from now on", issueId)
            } catch (e: Exception) {
                logger.warn("Roadmap: ticket {} not updated: {}", issueId, e.message)
            }
        }, WEBHOOK_DELAY_S, TimeUnit.SECONDS)
    }

    internal fun fullSync(): SyncResult {
        val items = repository.findAll().filter { it.ticketKey != null }.associateBy { it.ticketKey!! }.toMutableMap()
        val counts = SyncCounts()
        val sectionsBefore = publishedSections()
        val projects = paced { planeApiService.listProjects() }
        projects.forEach { projectIdentifiers[it.id] = it.identifier }
        for (project in projects) {
            try {
                syncProject(project, items, counts)
                counts.okProjects += project.identifier
                forbiddenProjects -= project.id
            } catch (e: Exception) {
                counts.failed += project.identifier
                if (e is HttpClientErrorException.Forbidden) forbiddenProjects += project.id
                logger.warn("Roadmap sync: project {} skipped: {}", project.identifier, e.message)
            }
        }
        val missing = markMissing(items.values, counts)
        if (publishedSections() != sectionsBefore) scheduleAutoPublish()
        return SyncResult(counts.updated, counts.created, missing, counts.failed, utcNow())
    }

    private fun syncProject(project: PlaneApiService.ProjectEntry, items: MutableMap<String, RoadmapItem>, counts: SyncCounts) {
        val states = paced { planeApiService.projectStates(project.id) }.associateBy { it.id }
        val labels = paced { planeApiService.listLabels(project.id) }.associate { it.id to it.name }
        val areas = loadAreas(project.id, force = true)
        val issues = paced { planeApiService.listIssues(project.id) }
        for (issue in issues) {
            val key = "${project.identifier}-${issue.sequenceId}"
            val labelNames = issue.labels.mapNotNull { labels[it] }
            val candidate = isCandidate(labelNames)
            val existing = items[key]
            if (existing == null && !candidate) continue
            val item = existing ?: RoadmapItem(ticketKey = key).also { counts.created++ }
            if (existing != null) counts.updated++
            applyIssue(item, existing == null, PlaneIssue(project.id, issue.id, issue.name, states[issue.state], labelNames, areas[issue.id], candidate))
            items[key] = item
            counts.seen += key
        }
    }

    /** Punkte aus vollständig gelesenen Projekten, die Plane nicht mehr kennt. */
    private fun markMissing(items: Collection<RoadmapItem>, counts: SyncCounts): Int {
        val missing = items.filter {
            it.ticketKey!!.substringBeforeLast('-') in counts.okProjects && it.ticketKey !in counts.seen && !it.missingInPlane
        }
        missing.forEach {
            it.missingInPlane = true
            repository.save(it)
        }
        return missing.size
    }

    internal fun refreshIssue(projectIdHint: String?, issueId: String) {
        val existing = repository.findByPlaneIssueId(issueId)
        val projectId = projectIdHint ?: existing?.planeProjectId ?: return
        val issue = paced { planeApiService.getIssue(projectId, issueId) } ?: return
        val identifier = projectIdentifier(projectId) ?: return
        val labels = paced { planeApiService.listLabels(projectId) }.associate { it.id to it.name }
        val labelNames = issue.labels.mapNotNull { labels[it] }
        val candidate = isCandidate(labelNames)
        val key = "$identifier-${issue.sequenceId}"
        val known = existing ?: repository.findByTicketKey(key)
        val item = known ?: if (candidate) RoadmapItem(ticketKey = key) else return
        val state = paced { planeApiService.projectStates(projectId) }.firstOrNull { it.id == issue.state }
        val oldState = item.planeState
        val sectionBefore = if (known != null && item.published) roadmapService.section(item) else null
        applyIssue(item, known == null, PlaneIssue(projectId, issue.id, issue.name, state, labelNames, loadAreas(projectId, force = false)[issue.id], candidate))
        if (oldState != item.planeState) logger.info("Roadmap: {} caught up, state {} → {}", key, oldState, item.planeState)
        if (sectionBefore != null && roadmapService.section(item) != sectionBefore) scheduleAutoPublish()
    }

    private fun projectIdentifier(projectId: String): String? =
        projectIdentifiers[projectId]
            ?: paced { planeApiService.listProjects() }.also { list -> list.forEach { projectIdentifiers[it.id] = it.identifier } }
                .firstOrNull { it.id == projectId }?.identifier

    private fun isCandidate(labelNames: List<String>): Boolean = labelNames.any { it in roadmapConfig.candidateLabels }

    /** Status zuerst: [RoadmapService.applyPlaneState] braucht den alten `planeState`. */
    private fun applyIssue(item: RoadmapItem, isNew: Boolean, issue: PlaneIssue) {
        if (isNew) markIfAlreadyLive(item, issue.state) else roadmapService.applyPlaneState(item, issue.state?.name)
        item.planeProjectId = issue.projectId
        item.planeIssueId = issue.issueId
        item.planeTitle = issue.title.take(TITLE_MAX)
        item.planeState = issue.state?.name
        item.planeStateGroup = issue.state?.group
        item.planeLabels = issue.labelNames.joinToString(", ").take(LABELS_MAX)
        item.planeArea = issue.area
        item.labelCandidate = issue.candidate
        item.missingInPlane = false
        item.lastSyncedAt = utcNow()
        repository.save(item)
    }

    private fun publishedSections(): Map<Long?, RoadmapSection> =
        repository.findAll().filter { it.published }.associate { it.id to roadmapService.section(it) }

    /**
     * Roadmap-Post und `roadmap.json` neu schreiben, nachdem der Abgleich einen freigeschalteten Punkt
     * verschoben hat. Mehrere Wechsel kurz hintereinander (z. B. ein Rollout mit vielen Tickets) werden
     * über [RoadmapConfig.autoPublishDelaySeconds] zu einer Bearbeitung zusammengefasst. Nur wenn diese
     * Instanz an Discord sendet und nur, wenn sich der Post-Inhalt gegenüber dem letzten Stand wirklich ändert.
     */
    internal fun scheduleAutoPublish() {
        if (!roadmapConfig.autoPublish || !discordGateway.sendsToDiscord()) return
        autoPublishTask?.cancel(false)
        autoPublishTask = executor.schedule({ autoPublish() }, roadmapConfig.autoPublishDelaySeconds, TimeUnit.SECONDS)
    }

    private fun autoPublish() {
        try {
            val preview = publishService.preview()
            if (!preview.postAvailable || !preview.changed) return
            lastAutoPublishError = when (val r = publishService.publish(null)) {
                is RoadmapPublishService.Result.Ok -> {
                    logger.info("Roadmap post edited automatically: {} added, {} moved, {} removed", preview.added.size, preview.moved.size, preview.removed.size)
                    null
                }
                is RoadmapPublishService.Result.Fail -> {
                    logger.warn("Roadmap post not edited automatically: {}", r.error)
                    r.error
                }
            }
        } catch (e: Exception) {
            logger.warn("Roadmap post not edited automatically: {}", e.message, e)
            lastAutoPublishError = UiMessage("deploy.roadmap.auto-publish-exception", e.message.orEmpty())
        }
    }

    /** Für das Verknüpfen von Hand auf `/roadmap`: Ticket über das Kürzel holen und eintragen. */
    fun linkTicket(item: RoadmapItem, key: String): Boolean {
        if (repository.findByTicketKey(key) != null) return false
        val issue = planeApiService.findIssueByKey(key) ?: return false
        item.ticketKey = key
        item.planeProjectId = issue.project
        item.planeIssueId = issue.id
        item.manuallyLinked = true
        repository.save(item)
        executor.execute {
            try {
                refreshIssue(issue.project, issue.id)
            } catch (e: Exception) {
                logger.warn("Roadmap: {} not updated after linking: {}", key, e.message)
            }
        }
        return true
    }

    /** Ein Kandidat, der beim ersten Auftauchen schon live ist, ging vor der Roadmap raus. */
    private fun markIfAlreadyLive(item: RoadmapItem, state: PlaneApiService.StateEntry?) {
        if (state == null) return
        val live = state.name.equals(roadmapConfig.liveState, ignoreCase = true) ||
            (state.group == COMPLETED_GROUP && roadmapConfig.stateSections.keys.none { it.equals(state.name, ignoreCase = true) })
        if (!live) return
        item.changelogSentAt = utcNow()
        item.releasedBy = "schon live beim ersten Abgleich"
    }

    private fun markDeleted(issueId: String) {
        repository.findByPlaneIssueId(issueId)?.let {
            it.missingInPlane = true
            repository.save(it)
        }
    }

    private fun loadAreas(projectId: String, force: Boolean): Map<String, String> {
        if (!force) areaCache[projectId]?.takeIf { System.currentTimeMillis() - it.at < MODULE_CACHE_MS }?.let { return it.byIssue }
        val modules = paced { planeApiService.listModules(projectId) }
            .filter { it.name in roadmapConfig.areas }
            .sortedBy { roadmapConfig.areas.indexOf(it.name) }
        val byIssue = mutableMapOf<String, String>()
        modules.forEach { module ->
            paced { planeApiService.listModuleIssueIds(projectId, module.id) }.forEach { byIssue.putIfAbsent(it, module.name) }
        }
        areaCache[projectId] = AreaMap(byIssue, System.currentTimeMillis())
        return byIssue
    }

    private fun <T> paced(call: () -> T): T {
        var attempt = 0
        while (true) {
            val wait = lastCallAt + CALL_GAP_MS - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            lastCallAt = System.currentTimeMillis()
            try {
                return call()
            } catch (e: HttpClientErrorException.TooManyRequests) {
                if (++attempt > RATE_LIMIT_RETRIES) throw e
                logger.info("Plane request limit reached, roadmap sync waits 30 s")
                Thread.sleep(RATE_LIMIT_WAIT_MS)
            }
        }
    }
}
