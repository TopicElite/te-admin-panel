package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.entities.ResourceRestartMode
import de.topicelite.admin_panel.entities.ResourceUpdateRun
import de.topicelite.admin_panel.entities.ResourceUpdateRunRepository
import de.topicelite.admin_panel.entities.ResourceUpdateStatus
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.RunningResource
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.gameserver.ServerBusyException
import de.topicelite.admin_panel.gameserver.ServerFileLocks
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.gameserver.files.TreeBackup
import de.topicelite.admin_panel.gameserver.files.WriteMode
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategies
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.services.deploy.DeployBackupCleanupService
import de.topicelite.admin_panel.services.txadmin.TxAdminRights
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionalEventListener
import java.nio.file.Path
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/** What the page shows for one running resource that has an official release. */
enum class UpdateRowState(val labelKey: String) {
    CURRENT("updates.state.current"),
    UPDATE("updates.state.update"),
    DEVELOPMENT("updates.state.development"),
    BRIDGE_TOO_OLD("updates.state.bridge-too-old"),
    PANEL_TOO_OLD("updates.state.panel-too-old"),
    WORKING("updates.state.working"),
    READY("updates.state.ready"),
    WAITING("updates.state.waiting"),
    FAILED("updates.state.failed");

    /** The page offers "update" in this state. */
    val offersUpdate: Boolean get() = this == UPDATE || this == DEVELOPMENT || this == FAILED
}

data class UpdateRow(
    val resource: String,
    val running: String?,
    val latest: ReleasedResource,
    val state: UpdateRowState,
    val needsBridge: String?,
    val last: ResourceUpdateRun?,
    /** Live servers only: the active update to this release on a test server, the one a live update takes over. */
    val tested: ResourceUpdateRun? = null,
)

/** Outcome of a button; [runId] = the update the page follows next. */
data class UpdateResult(val ok: Boolean, val message: UiMessage, val runId: Long? = null)

/**
 * One-click updates of te resources (a live server takes over a tested update): plan (download, check, compare) → the person confirms the plan →
 * backup → write → restart → te_bridge reports the new version. Every step that touches the network or the server runs
 * in the background; the page follows [status]. The folder is written only under the server's file lock (shared with
 * deploy transfers), and only after the plan is made again against the folder as it is then: whatever changed in
 * between makes the update stop instead of overwriting it.
 */
@BelongsToModule("resource-updates")
@Service
class ResourceUpdateService(
    private val servers: GameServerService,
    private val files: GameServerFiles,
    private val releases: OfficialReleases,
    private val artifacts: ReleaseArtifacts,
    strategies: TransferStrategies,
    private val locks: ServerFileLocks,
    private val runs: ResourceUpdateRunRepository,
    private val audit: PanelAuditEntryRepository,
    private val restarts: ResourceRestarts,
    private val deployConfig: DeployConfig,
    @Value("\${spring.application.version:unknown}") panelVersion: String,
) {
    private val logger = LoggerFactory.getLogger(ResourceUpdateService::class.java)
    private val backups = TreeBackup(strategies)
    private val panelRelease: SemanticVersion? = SemanticVersion.parse(panelVersion)?.copy(preRelease = emptyList())
    private val pool = Executors.newFixedThreadPool(2) { r -> Thread(r, "resource-update").apply { isDaemon = true } }

    /** Where background work runs; tests run it in place. */
    internal var background: (() -> Unit) -> Unit = { work -> pool.execute(work) }

    // ---- what the page shows ----

    fun rows(server: GameServer): List<UpdateRow> {
        val running = RunningResources.read(server.resources).orEmpty()
        val released = releases.all()
        val bridge = bridgeRelease(running)
        return running.filter { it.name in released }.map { resource ->
            val latest = released.getValue(resource.name)
            val last = server.id?.let { runs.findFirstByServerIdAndResourceOrderByCreatedAtDescIdDesc(it, resource.name) }
            val needs = latest.bridgeMin?.takeIf { bridge != null && it > bridge }?.toString()
            val tested = if (server.kind == GameServerKind.LIVE) testedRun(resource.name, latest.version.toString()) else null
            UpdateRow(resource.name, resource.version, latest, state(resource, latest, needs, last), needs, last, tested)
        }.sortedBy { it.resource }
    }

    private fun state(resource: RunningResource, latest: ReleasedResource, needsBridge: String?, last: ResourceUpdateRun?): UpdateRowState {
        when (last?.status) {
            ResourceUpdateStatus.PLANNED, ResourceUpdateStatus.DOWNLOADING, ResourceUpdateStatus.BACKED_UP -> return UpdateRowState.WORKING
            ResourceUpdateStatus.VERIFIED -> return UpdateRowState.READY
            ResourceUpdateStatus.INSTALLED, ResourceUpdateStatus.WAITING_FOR_RESTART -> return UpdateRowState.WAITING
            ResourceUpdateStatus.FAILED, ResourceUpdateStatus.INTERRUPTED -> if (last.toVersion == latest.version.toString()) return UpdateRowState.FAILED
            else -> Unit
        }
        val running = SemanticVersion.parse(resource.version)
        return when {
            running != null && !running.isPreRelease && running >= latest.version -> UpdateRowState.CURRENT
            needsBridge != null -> UpdateRowState.BRIDGE_TOO_OLD
            panelTooOld(resource.name, latest) -> UpdateRowState.PANEL_TOO_OLD
            running == null || running.isPreRelease -> UpdateRowState.DEVELOPMENT
            else -> UpdateRowState.UPDATE
        }
    }

    fun history(server: GameServer): List<ResourceUpdateRun> = server.id?.let(runs::findTop50ByServerIdOrderByCreatedAtDescIdDesc).orEmpty()

    fun find(id: Long): ResourceUpdateRun? = runs.findById(id).orElse(null)

    /** Owners and admins always, everybody else with the right of the server kind. */
    fun mayUpdate(webUser: WebUser, server: GameServer): Boolean = webUser.administrator || webUser.effectivePermissions().let {
        if (server.kind == GameServerKind.LIVE) it.canUpdateResourcesLive else it.canUpdateResourcesTest
    }

    /**
     * A live update without a tested one is the owner's call alone and needs a reason: nobody has seen this archive run.
     * The test is the same release active on a test server; that its archive is the same is checked after the download.
     */
    fun mayUpdateUntested(webUser: WebUser, server: GameServer): Boolean = server.kind == GameServerKind.LIVE && webUser.panelOwner

    private fun testedRun(resource: String, version: String): ResourceUpdateRun? {
        val testServers = servers.all().filter { it.kind == GameServerKind.TEST }.mapNotNull { it.id }.toSet()
        return runs.findAllByResourceAndToVersionAndStatus(resource, version, ResourceUpdateStatus.ACTIVE)
            .filter { it.serverId in testServers }
            .maxByOrNull { it.finishedAt ?: it.createdAt }
    }

    /** "Restart now" also needs the right to control resources, the command goes through txAdmin. */
    fun mayRestartNow(webUser: WebUser, server: GameServer): Boolean =
        restarts.available(server) && (webUser.administrator || TxAdminRights.of(webUser.effectivePermissions(), server.kind).manageResources)

    fun mayView(webUser: WebUser): Boolean = webUser.administrator || webUser.effectivePermissions().let { it.canUpdateResourcesTest || it.canUpdateResourcesLive }

    // ---- step 1: plan ----

    /** Starts the plan of an update to the latest release; the page shows it once the run is [ResourceUpdateStatus.VERIFIED]. */
    fun plan(server: GameServer, resource: String, webUser: WebUser, reason: String? = null): UpdateResult {
        if (!mayUpdate(webUser, server)) return refused("updates.error.no-right", server.name)
        if (!files.isAvailable(server, ServerRoot.RESOURCES)) return refused("updates.error.no-files", server.name)
        val row = rows(server).firstOrNull { it.resource == resource } ?: return refused("updates.error.not-offered", resource)
        when (row.state) {
            UpdateRowState.BRIDGE_TOO_OLD -> return refused("updates.error.bridge-too-old", resource, row.needsBridge)
            UpdateRowState.PANEL_TOO_OLD -> return refused("updates.error.panel-too-old", row.latest.version.toString())
            UpdateRowState.WORKING, UpdateRowState.WAITING -> return refused("updates.error.busy", resource)
            UpdateRowState.CURRENT -> return refused("updates.error.current", resource)
            else -> Unit
        }
        val untestedReason = reason?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_REASON)
        if (server.kind == GameServerKind.LIVE && row.tested == null) {
            if (!mayUpdateUntested(webUser, server)) return refused("updates.error.live-untested", resource, row.latest.version.toString())
            if (untestedReason == null) return refused("updates.error.reason-missing")
        }
        val reported = RunningResources.read(server.resources).orEmpty().first { it.name == resource }
        val run = runs.save(
            ResourceUpdateRun(
                serverId = server.id, serverName = server.name, resource = resource, folder = reported.folder,
                fromVersion = reported.version, toVersion = row.latest.version.toString(), repo = row.latest.repo.slug,
                releaseTag = row.latest.tag, status = ResourceUpdateStatus.DOWNLOADING,
                createdById = webUser.id, createdByName = AuditActor.of(webUser).take(128),
                sourceUpdateId = row.tested?.id, reason = if (row.tested == null) untestedReason else null,
            )
        )
        val id = run.id!!
        when {
            row.tested != null -> log(id, "updates.log.tested", row.tested.serverName, row.tested.id)
            server.kind == GameServerKind.LIVE -> log(id, "updates.log.untested", untestedReason)
        }
        background { guarded(id) { preparePlan(id, server, row, reported) } }
        return UpdateResult(true, UiMessage("updates.msg.planning", resource, server.name), id)
    }

    private fun preparePlan(id: Long, server: GameServer, row: UpdateRow, reported: RunningResource) {
        val target = files.open(server, ServerRoot.RESOURCES)
        val folder = when (val found = ResourceFolders.find(target, row.resource, reported.folder, reported.version)) {
            is FolderLookup.Found -> found.folder
            FolderLookup.Missing -> throw UpdateException("No folder for ${row.resource}", UiMessage("updates.error.no-folder", row.resource))
            is FolderLookup.Ambiguous -> throw UpdateException("Several folders for ${row.resource}", UiMessage("updates.error.ambiguous-folder", row.resource, found.folders.joinToString(", ")))
        }
        update(id) { it.folder = folder }
        log(id, "updates.log.folder", folder)
        probe(target, folder)
        log(id, "updates.log.writable")

        val fresh = artifacts.fetch(row.latest.repo, row.latest.tag, row.latest.archive)
        row.tested?.zipSha256?.let { tested ->
            if (!tested.equals(fresh.sha256, ignoreCase = true)) {
                throw UpdateException("Archive differs from the tested one", UiMessage("updates.error.not-tested-archive", row.latest.archive))
            }
        }
        update(id) { it.zipSha256 = fresh.sha256 }
        log(id, "updates.log.verified", row.latest.archive, fresh.sha256)
        val old = oldArchive(id, row)
        val plan = makePlan(target, folder, row.resource, fresh.path, old)
        update(id) {
            it.plan = plan.toJson()
            it.status = ResourceUpdateStatus.VERIFIED
        }
        log(id, "updates.log.planned", plan.writes.size, plan.deletes.size, plan.conflicts.size, plan.kept.size)
    }

    /** The archive of the running version, to tell shipped files from the operator's; `null` → nothing gets deleted. */
    private fun oldArchive(id: Long, row: UpdateRow): VerifiedArtifact? {
        val running = find(id)?.fromVersion?.let(SemanticVersion::parse)?.takeIf { !it.isPreRelease } ?: return null.also {
            log(id, "updates.log.no-old")
        }
        val tag = row.latest.repo.releaseTag(row.resource, running)
        return try {
            artifacts.fetch(row.latest.repo, tag, "${row.resource}-$running.zip").also { log(id, "updates.log.old", tag) }
        } catch (e: UpdateException) {
            log(id, "updates.log.no-old-release", tag, e.message)
            null
        }
    }

    private fun makePlan(target: FileAccess, folder: String, resource: String, fresh: Path, old: VerifiedArtifact?): ResourceUpdatePlan {
        val newArchive = ResourceArchive.read(fresh, resource, artifacts.maxBytes())
        val oldArchive = old?.let { ResourceArchive.read(it.path, resource, artifacts.maxBytes()) }
        val current = ResourceFolders.read(target, folder, newArchive.files.keys + oldArchive?.files?.keys.orEmpty())
        val linked = current.links.filter { it in newArchive.files || oldArchive?.files?.containsKey(it) == true }
        if (linked.isNotEmpty()) throw UpdateException("Links in $folder", UiMessage("updates.error.links", folder, linked.joinToString(", ")))
        val rules = KeepRules(resource, KeepRules.fromManifest(newArchive.manifest))
        return ResourceUpdatePlan.of(newArchive.files.mapValues { it.value.sha256 }, oldArchive?.files?.mapValues { it.value.sha256 }, current.hashes, rules)
            .copy(oldTag = old?.tag, oldSha256 = old?.sha256)
    }

    /** `:ro` mounts and missing rights show here, before anything is downloaded. */
    private fun probe(target: FileAccess, folder: String) {
        val parent = RelativePath.parse(folder).parent.toString()
        val probe = if (parent.isEmpty()) PROBE else "$parent/$PROBE"
        try {
            target.write(probe, ByteArray(0), WriteMode.UPSERT)
            target.delete(probe)
        } catch (e: Exception) {
            throw UpdateException("Not writable: ${e.message}", UiMessage("updates.error.not-writable", folder, e.message))
        }
    }

    // ---- step 2: install ----

    /** [takeNew] = conflicting files whose new version the person chose; everything else of the plan as shown. */
    fun install(id: Long, takeNew: Set<String>, mode: ResourceRestartMode, webUser: WebUser): UpdateResult {
        val run = find(id) ?: return refused("updates.error.unknown")
        val server = serverOf(run) ?: return refused("updates.error.server-gone", run.serverName)
        if (!mayUpdate(webUser, server)) return refused("updates.error.no-right", server.name)
        if (run.status != ResourceUpdateStatus.VERIFIED) return refused("updates.error.not-ready", run.resource)
        if (mode == ResourceRestartMode.NOW && !mayRestartNow(webUser, server)) return refused("updates.error.no-restart-right", server.name)
        val plan = ResourceUpdatePlan.fromJson(run.plan) ?: return refused("updates.error.not-ready", run.resource)
        val chosen = plan.choose(takeNew.intersect(plan.conflicts.map { it.path }.toSet()))
        update(id) {
            it.plan = chosen.toJson()
            it.restartMode = mode
            it.status = ResourceUpdateStatus.PLANNED
        }
        background { guarded(id) { installLocked(id, server, chosen, mode, webUser) } }
        return UpdateResult(true, UiMessage("updates.msg.installing", run.resource, server.name), id)
    }

    private fun installLocked(id: Long, server: GameServer, chosen: ResourceUpdatePlan, mode: ResourceRestartMode, webUser: WebUser) {
        val run = find(id) ?: return
        try {
            locks.hold(server, ServerFileLocks.Purpose.RESOURCE_UPDATE, "update ${run.resource} #$id") { carryOut(id, server, chosen, mode, webUser) }
        } catch (e: ServerBusyException) {
            throw UpdateException("Busy: ${e.holder}", UiMessage("updates.error.locked", server.name, e.holder))
        }
    }

    private fun carryOut(id: Long, server: GameServer, chosen: ResourceUpdatePlan, mode: ResourceRestartMode, webUser: WebUser) {
        val run = find(id) ?: return
        val folder = run.folder ?: throw UpdateException("No folder", UiMessage("updates.error.no-folder", run.resource))
        val repo = OfficialRepo.ofSlug(run.repo) ?: throw UpdateException("Unknown repository", UiMessage("updates.error.unknown"))
        val fresh = artifacts.cached(repo, run.releaseTag, "${run.resource}-${run.toVersion}.zip", run.zipSha256.orEmpty())
            ?: throw UpdateException("Archive gone", UiMessage("updates.error.archive-gone", run.resource))
        val old = chosen.oldTag?.let { tag ->
            val version = run.fromVersion ?: return@let null
            artifacts.cached(repo, tag, "${run.resource}-$version.zip", chosen.oldSha256.orEmpty())
        }
        val target = files.open(server, ServerRoot.RESOURCES)
        val again = makePlan(target, folder, run.resource, fresh.path, old)
        if (again.files.map { it.path to it.action } != chosen.files.map { it.path to it.action }) {
            throw UpdateException("Folder changed since the plan", UiMessage("updates.error.folder-changed", folder))
        }

        val backupDir = Path.of(deployConfig.backupPath, DeployBackupCleanupService.RESOURCE_UPDATES, id.toString(), SystemTime.nowLocal().format(STAMP))
        val emit: (String) -> Unit = { line -> appendLog(id, line) }
        val backup = try {
            backups.backup(target, listOf(folder), backupDir, emit)
        } catch (e: Exception) {
            throw UpdateException("Backup failed: ${e.message}", UiMessage("updates.error.backup", e.message))
        }
        update(id) {
            it.backupDir = backupDir.toString()
            it.backupLocation = files.location(server, ServerRoot.RESOURCES)
            it.status = ResourceUpdateStatus.BACKED_UP
        }

        val archive = ResourceArchive.read(fresh.path, run.resource, artifacts.maxBytes())
        try {
            chosen.writes.forEach { file ->
                archive.open(file.path).use { input -> target.writeFrom("$folder/${file.path}", input, WriteMode.UPSERT) }
                log(id, "updates.log.written", file.path)
            }
            chosen.deletes.forEach { file ->
                target.delete("$folder/${file.path}")
                log(id, "updates.log.deleted", file.path)
            }
        } catch (e: Exception) {
            appendLog(id, "ERROR: ${e.message}")
            backups.restore(target, backup, listOf(folder), emit)
            throw UpdateException("Install failed: ${e.message}", UiMessage("updates.error.install", e.message))
        }
        backups.adoptPermissions(target, folder, emit)
        val origin = run.sourceUpdateId?.let { ", tested in #$it" } ?: run.reason?.let { ", untested: $it" }.orEmpty()
        auditEntry(server, run.resource, "installed ${run.toVersion} (from ${run.fromVersion ?: "?"}, ${run.releaseTag}$origin)", AuditActor.of(webUser))
        restart(id, server, run.resource, mode, webUser)
    }

    private fun restart(id: Long, server: GameServer, resource: String, mode: ResourceRestartMode, webUser: WebUser) {
        if (mode == ResourceRestartMode.NEXT_RESTART) {
            update(id) { it.status = ResourceUpdateStatus.INSTALLED }
            log(id, "updates.log.next-restart")
            return
        }
        val problem = restarts.restart(server, resource, webUser.user)
        if (problem != null) {
            update(id) { it.status = ResourceUpdateStatus.INSTALLED }
            log(id, "updates.log.restart-failed")
            appendLog(id, StoredText.of(problem) ?: problem.key)
            return
        }
        update(id) {
            it.status = ResourceUpdateStatus.WAITING_FOR_RESTART
            it.restartedAt = utcNow()
        }
        log(id, "updates.log.restarted", resource)
    }

    // ---- step 3: confirmation by te_bridge ----

    /** te_bridge reported its resources anew: an update waiting on this server is active once its version runs. */
    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(event: GameServerChangedEvent) {
        if (event.deleted) return
        val waiting = runs.findAllByStatusIn(WAITING).filter { it.serverId == event.serverId }
        if (waiting.isEmpty()) return
        val running = RunningResources.read(servers.all().firstOrNull { it.id == event.serverId }?.resources).orEmpty().associateBy { it.name }
        waiting.forEach { run -> confirm(run, running[run.resource]) }
    }

    private fun confirm(run: ResourceUpdateRun, reported: RunningResource?) {
        if (reported?.version != run.toVersion) return
        val id = run.id ?: return
        if (reported.compatible == false) {
            finish(id, ResourceUpdateStatus.FAILED)
            log(id, "updates.log.incompatible", run.resource, reported.bridgeMin)
            return
        }
        finish(id, ResourceUpdateStatus.ACTIVE)
        log(id, "updates.log.active", run.resource, run.toVersion)
    }

    /** A restart that went out and brought no report of the new version in time: the person should look. */
    @Scheduled(fixedDelay = 30_000)
    fun timeouts() {
        val limit = utcNow().minus(CONFIRM_WAIT)
        runs.findAllByStatusIn(listOf(ResourceUpdateStatus.WAITING_FOR_RESTART))
            .filter { it.restartedAt?.isBefore(limit) == true }
            .forEach { run ->
                finish(run.id!!, ResourceUpdateStatus.FAILED)
                log(run.id!!, "updates.log.no-report", run.resource, CONFIRM_WAIT.toMinutes())
            }
    }

    /** Work the panel was doing when it stopped; a half-written folder still has its backup. */
    @EventListener(ApplicationReadyEvent::class)
    fun markInterrupted() {
        runs.findAllByStatusIn(listOf(ResourceUpdateStatus.PLANNED, ResourceUpdateStatus.DOWNLOADING, ResourceUpdateStatus.BACKED_UP)).forEach { run ->
            finish(run.id!!, ResourceUpdateStatus.INTERRUPTED)
            log(run.id!!, "updates.log.interrupted")
        }
    }

    // ---- the way back ----

    fun mayRollBack(webUser: WebUser, run: ResourceUpdateRun): Boolean {
        val server = serverOf(run) ?: return false
        return run.status.mayRollBack && run.backupDir != null && mayUpdate(webUser, server) &&
            TreeBackup.status(run.backupDir, deployConfig.backupRetentionDays).available
    }

    fun rollBack(id: Long, webUser: WebUser): UpdateResult {
        val run = find(id) ?: return refused("updates.error.unknown")
        val server = serverOf(run) ?: return refused("updates.error.server-gone", run.serverName)
        if (!mayRollBack(webUser, run)) return refused("updates.error.no-rollback", run.resource)
        if (run.backupLocation != files.location(server, ServerRoot.RESOURCES)) return refused("updates.error.moved", server.name)
        val mode = if (run.restartMode == ResourceRestartMode.NOW && mayRestartNow(webUser, server)) ResourceRestartMode.NOW else ResourceRestartMode.NEXT_RESTART
        update(id) { it.status = ResourceUpdateStatus.PLANNED }
        background {
            guarded(id) {
                try {
                    locks.hold(server, ServerFileLocks.Purpose.RESOURCE_UPDATE, "rollback ${run.resource} #$id") {
                        backups.rollback(files.open(server, ServerRoot.RESOURCES), run.backupDir!!, listOf(run.folder!!)) { appendLog(id, it) }
                    }
                } catch (e: ServerBusyException) {
                    throw UpdateException("Busy: ${e.holder}", UiMessage("updates.error.locked", server.name, e.holder))
                }
                update(id) {
                    it.status = ResourceUpdateStatus.ROLLED_BACK
                    it.rolledBackAt = utcNow()
                    it.rolledBackById = webUser.id
                    it.finishedAt = utcNow()
                }
                auditEntry(server, run.resource, "rolled back to ${run.fromVersion ?: "?"} (update #$id)", AuditActor.of(webUser))
                if (mode == ResourceRestartMode.NEXT_RESTART) {
                    log(id, "updates.log.next-restart")
                } else {
                    val problem = restarts.restart(server, run.resource, webUser.user)
                    if (problem == null) log(id, "updates.log.restarted", run.resource)
                    else {
                        log(id, "updates.log.restart-failed")
                        appendLog(id, StoredText.of(problem) ?: problem.key)
                    }
                }
            }
        }
        return UpdateResult(true, UiMessage("updates.msg.rolling-back", run.resource, server.name), id)
    }

    // ---- helpers ----

    /** Every failure of a background step ends the run as FAILED with the reason in its log, never silently. */
    private fun guarded(id: Long, work: () -> Unit) {
        try {
            work()
        } catch (e: UpdateException) {
            logger.info("Resource update #{} failed: {}", id, e.message)
            appendLog(id, "ERROR: " + (StoredText.of(e.ui) ?: e.message.orEmpty()))
            finish(id, ResourceUpdateStatus.FAILED)
        } catch (e: Exception) {
            logger.warn("Resource update #{} failed: {}", id, e.message, e)
            appendLog(id, "ERROR: ${e.message}")
            finish(id, ResourceUpdateStatus.FAILED)
        }
    }

    private fun bridgeRelease(running: List<RunningResource>): SemanticVersion? =
        running.firstOrNull { it.name == BRIDGE }?.version?.let(SemanticVersion::parse)?.copy(preRelease = emptyList())

    /** te_bridge speaks the routes of the panel it was released with: never newer than the panel running. */
    private fun panelTooOld(resource: String, latest: ReleasedResource): Boolean {
        if (resource != BRIDGE) return false
        val tagVersion = SemanticVersion.parse(latest.tag) ?: return true
        val panel = panelRelease ?: return true
        return tagVersion > panel
    }

    private fun serverOf(run: ResourceUpdateRun): GameServer? = servers.all().firstOrNull { it.id == run.serverId }

    @Synchronized
    private fun update(id: Long, change: (ResourceUpdateRun) -> Unit) {
        val run = find(id) ?: return
        change(run)
        runs.save(run)
    }

    private fun finish(id: Long, status: ResourceUpdateStatus) = update(id) {
        it.status = status
        it.finishedAt = utcNow()
    }

    private fun log(id: Long, key: String, vararg args: Any?) = appendLog(id, StoredText.of(key, *args))

    private fun appendLog(id: Long, line: String) = update(id) {
        val text = (it.log?.let { log -> "$log\n" } ?: "") + "${SystemTime.nowLocal().format(TIME)} $line"
        it.log = if (text.length > MAX_LOG) text.takeLast(MAX_LOG) else text
    }

    private fun auditEntry(server: GameServer, resource: String, value: String, actor: String) {
        audit.save(PanelAuditEntry(kind = AuditKind.UPDATE, subject = "${server.key}:$resource".take(128), newValue = value, changedBy = actor))
    }

    private fun refused(key: String, vararg args: Any?) = UpdateResult(false, UiMessage(key, *args))

    companion object {
        const val BRIDGE = "te_bridge"
        private const val PROBE = ".te-update-probe"
        private const val MAX_LOG = 60_000
        const val MAX_REASON = 500
        val CONFIRM_WAIT: Duration = Duration.ofMinutes(2)
        private val WAITING = listOf(ResourceUpdateStatus.INSTALLED, ResourceUpdateStatus.WAITING_FOR_RESTART)
        private val STAMP = DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss")
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
    }
}
