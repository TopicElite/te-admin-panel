package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.services.database.ChangelogEntryService
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.deploy.DeployRights
import de.topicelite.admin_panel.services.deploy.DeployRoute
import de.topicelite.admin_panel.services.deploy.DeployRouteException
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.services.deploy.DeployPaths
import de.topicelite.admin_panel.services.deploy.DeployTransferService
import de.topicelite.admin_panel.services.deploy.DeployTransferSseService
import de.topicelite.admin_panel.services.deploy.FilesPublishedEvent
import de.topicelite.admin_panel.services.deploy.TransferOutcome
import de.topicelite.admin_panel.services.fivem.InventoryWorkflowService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.server.ResponseStatusException
import jakarta.servlet.http.HttpServletResponse

/**
 * Deploy requests `/deploy`: list, team log, create, edit, withdraw, transfer with live progress (SSE), rollback
 * and marking as done. Transfer and rollback need the manage right plus the right for the target's kind.
 */
@Controller
@RequestMapping("/deploy")
class DeployController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val deployRequestService: DeployRequestService,
    private val deployTransferService: DeployTransferService,
    private val deployTransferSseService: DeployTransferSseService,
    private val notificationService: NotificationService,
    private val inventoryWorkflowService: InventoryWorkflowService,
    private val events: ApplicationEventPublisher,
    private val planeDeploySyncService: PlaneDeploySyncService,
    private val planeConfig: PlaneConfig,
    private val changelogEntryService: ChangelogEntryService,
    private val deployRoutes: DeployRoutes,
    private val deployConfig: DeployConfig,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(DeployController::class.java)

    @GetMapping
    fun list(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayView(webUser)) return NO_PERMISSION
        changelogEntryService.backfill()
        val requests = deployRequestService.getAll()
        val rollbackExpiry = requests
            .filter { it.status in setOf(DeployRequestStatus.DEPLOYED, DeployRequestStatus.PUBLISHED, DeployRequestStatus.ROLLBACK_FAILED) }
            .mapNotNull { req -> req.id?.let { id -> deployTransferService.backupStatus(req).takeIf { it.available }?.let { id to it.expiresAt } } }
            .toMap()

        model.addAttribute("webUser", webUser)
        model.addAttribute("requests", requests)
        model.addAttribute("deployedCount", changelogEntryService.countReady())
        model.addAttribute("categories", DeployCategory.entries)
        model.addAttribute("changeTypes", DeployChangeType.entries)
        model.addAttribute("rollbackExpiry", rollbackExpiry)
        model.addAttribute("backupRetentionDays", deployConfig.backupRetentionDays)
        model.addAttribute("transferable", requests.filter { mayCarryOut(webUser, it) }.mapNotNull { it.id }.toSet())
        // Source and target name the same folder: the transfer would be refused, the row says so instead of offering it
        model.addAttribute("sameFolder", requests.filter { deployRequestService.completable(it) && deployRoutes.sameFolder(it.sourceServer, it.targetServer) }
            .mapNotNull { it.id }.toSet())
        model.addAttribute("planeBrowseBase", planeConfig.browseBase())
        return "deploy/list"
    }

    @GetMapping("/team-log")
    fun teamLog(
        authentication: Authentication,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) category: DeployCategory?,
        model: Model,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayView(webUser)) return NO_PERMISSION
        val query = q?.trim()?.lowercase().orEmpty()
        val entries = changelogEntryService.teamLog().filter { e ->
            (category == null || e.category == category) &&
                (query.isEmpty() || e.text.lowercase().contains(query) || e.ticketKeys.lowercase().contains(query) ||
                    e.createdBy?.lowercase()?.contains(query) == true || e.deployRequestId?.toString() == query)
        }
        model.addAttribute("webUser", webUser)
        model.addAttribute("entries", entries)
        model.addAttribute("q", q.orEmpty())
        model.addAttribute("category", category)
        model.addAttribute("categories", DeployCategory.entries)
        model.addAttribute("planeBrowseBase", planeConfig.browseBase())
        return "deploy/team-log"
    }

    @GetMapping("/create")
    fun createForm(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canCreateDeployRequest) return NO_PERMISSION
        model.addAttribute("webUser", webUser)
        model.addAttribute("categories", DeployCategory.entries)
        model.addAttribute("changeTypes", DeployChangeType.entries)
        model.addAttribute("planeEnabled", planeDeploySyncService.enabled())
        serverChoice(model, deployRoutes.defaultSource()?.key, deployRoutes.defaultTarget()?.key)
        return "deploy/create"
    }

    @PostMapping
    fun create(
        authentication: Authentication,
        @RequestParam filePaths: String,
        @RequestParam changelogMessage: String,
        @RequestParam(required = false) devNote: String?,
        @RequestParam category: DeployCategory,
        @RequestParam changeType: DeployChangeType,
        @RequestParam(required = false, defaultValue = "COPY") transferMode: DeployTransferMode,
        @RequestParam(required = false) planeTickets: String?,
        @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
        @RequestParam(required = false) sourceServer: String?,
        @RequestParam(required = false) targetServer: String?,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canCreateDeployRequest) return NO_PERMISSION
        val route = route(sourceServer, targetServer, transferMode, redirectAttributes) ?: return "redirect:/deploy"
        ChangelogLines.problemMessage(changelogMessage)?.let {
            redirectAttributes.addFlashAttribute("error", messages.get(it))
            return "redirect:/deploy"
        }
        // The file browser sends only real names, a hand-made POST can contain anything.
        DeployPaths.problemMessage(filePaths)?.let {
            redirectAttributes.addFlashAttribute("error", messages.get(it))
            return "redirect:/deploy"
        }
        val request = deployRequestService.createRequest(
            filePaths, changelogMessage, devNote, category, changeType, webUser, route, transferMode,
            PlaneDeploySyncService.parseKeys(planeTickets), ChangelogVisibility.of(changelogInternal),
        )
        notificationService.sendDeployRequestNotification(request)
        planeDeploySyncService.onCreated(request)
        redirectAttributes.addFlashAttribute("success", messages.get("deploy.request.flash.created", request.id.toString()))
        return "redirect:/deploy"
    }

    @GetMapping("/{id}/edit")
    fun editForm(authentication: Authentication, @PathVariable id: Long, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val request = deployRequestService.findEditable(id, webUser) ?: return "redirect:/deploy?NoPermission"
        model.addAttribute("webUser", webUser)
        model.addAttribute("pathsLocked", deployRequestService.pathsLocked(request))
        model.addAttribute("request", request)
        model.addAttribute("existingPaths", request.filePaths.split("\n").filter { it.isNotBlank() })
        model.addAttribute("categories", DeployCategory.entries)
        model.addAttribute("changeTypes", DeployChangeType.entries)
        model.addAttribute("planeEnabled", planeDeploySyncService.enabled())
        model.addAttribute("existingTickets", request.planeTickets.sorted())
        serverChoice(model, request.sourceServer?.key ?: deployRoutes.defaultSource()?.key, request.targetServer?.key)
        return "deploy/edit"
    }

    @PostMapping("/{id}/edit")
    fun edit(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam(required = false, defaultValue = "") filePaths: String,
        @RequestParam changelogMessage: String,
        @RequestParam(required = false) devNote: String?,
        @RequestParam category: DeployCategory,
        @RequestParam changeType: DeployChangeType,
        @RequestParam(required = false, defaultValue = "COPY") transferMode: DeployTransferMode,
        @RequestParam(required = false) planeTickets: String?,
        @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
        @RequestParam(required = false) sourceServer: String?,
        @RequestParam(required = false) targetServer: String?,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val request = deployRequestService.findEditable(id, webUser) ?: return "redirect:/deploy?NoPermission"
        var route: DeployRoute? = null
        ChangelogLines.problemMessage(changelogMessage, request.changelogMessage)?.let {
            redirectAttributes.addFlashAttribute("error", messages.get(it))
            return "redirect:/deploy"
        }
        if (!deployRequestService.pathsLocked(request)) {
            DeployPaths.problemMessage(filePaths)?.let {
                redirectAttributes.addFlashAttribute("error", messages.get(it))
                return "redirect:/deploy"
            }
            route = route(sourceServer, targetServer, transferMode, redirectAttributes) ?: return "redirect:/deploy"
        }
        val ticketsBefore = request.planeTickets.toSet()
        val saved = deployRequestService.updateRequest(
            request, filePaths, changelogMessage, devNote, category, changeType, transferMode,
            PlaneDeploySyncService.parseKeys(planeTickets), ChangelogVisibility.of(changelogInternal), route,
        )
        planeDeploySyncService.onEdited(saved, ticketsBefore)
        redirectAttributes.addFlashAttribute("success", messages.get("deploy.request.flash.saved", id.toString()))
        return "redirect:/deploy"
    }

    @PostMapping("/{id}/withdraw")
    fun withdraw(authentication: Authentication, @PathVariable id: Long, redirectAttributes: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val request = deployRequestService.findOwnedPending(id, webUser) ?: return "redirect:/deploy?NoPermission"
        val tickets = request.planeTickets.toSet()
        deployRequestService.withdraw(request)
        planeDeploySyncService.onWithdrawn(id, tickets)
        redirectAttributes.addFlashAttribute("success", messages.get("deploy.request.flash.withdrawn", id.toString()))
        return "redirect:/deploy"
    }

    @PostMapping("/{id}/complete")
    fun complete(authentication: Authentication, @PathVariable id: Long, redirectAttributes: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayCarryOut(webUser, id)) return NO_PERMISSION
        val deployed = deployRequestService.complete(id, webUser)
        if (deployed != null && deployed.status == DeployRequestStatus.DEPLOYED) {
            markConfigPublished(deployed)
            planeDeploySyncService.onDeployed(id)
            redirectAttributes.addFlashAttribute("success", messages.get("deploy.request.flash.completed", id.toString()))
        }
        return "redirect:/deploy"
    }

    private fun mayView(webUser: WebUser) =
        webUser.permissions.canCreateDeployRequest || webUser.permissions.canManageDeployRequests

    private fun route(source: String?, target: String?, mode: DeployTransferMode, redirectAttributes: RedirectAttributes): DeployRoute? =
        try {
            deployRoutes.resolve(source, target, mode)
        } catch (e: DeployRouteException) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.ui))
            null
        }

    private fun serverChoice(model: Model, source: String?, target: String?) {
        model.addAttribute("deployServers", deployRoutes.candidates())
        model.addAttribute("selectedSource", source)
        model.addAttribute("selectedTarget", target)
    }

    /** Transfer, rollback and marking as done: manage right plus the right for the kind of the target server. */
    private fun mayCarryOut(webUser: WebUser, request: DeployRequest): Boolean =
        webUser.permissions.canManageDeployRequests &&
            (request.targetServer == null || DeployRights.mayTransfer(webUser.permissions, request.targetServer!!.kind))

    private fun mayCarryOut(webUser: WebUser, id: Long): Boolean =
        deployRequestService.find(id)?.let { mayCarryOut(webUser, it) } ?: false

    /**
     * The generated config arrived at the default target: REVIEW → PUBLISHED, remembered deletions done.
     * A transfer to any other server publishes nothing. Files of script modules (garages …): [FilesPublishedEvent].
     */
    private fun markConfigPublished(request: DeployRequest) {
        if (request.targetServer == null || request.targetServer != deployRoutes.defaultTarget()) return
        val filePaths = request.filePaths
        if (inventoryWorkflowService.isInventoryDeploy(filePaths)) inventoryWorkflowService.markAllPublished()
        events.publishEvent(FilesPublishedEvent(filePaths.lines().map { it.trim() }.filter { it.isNotEmpty() }))
    }

    /**
     * [confirmedPaths]/[confirmedMode] = was der Freigebende im Dialog gesehen hat. Hat der Ersteller
     * die PENDING-Anfrage seither geaendert, startet nichts (die Seite laedt per done:STALE neu und zeigt den Grund).
     */
    @PostMapping("/{id}/execute")
    fun execute(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam(required = false) confirmedPaths: String?,
        @RequestParam(required = false) confirmedMode: DeployTransferMode?,
        @RequestParam(required = false) confirmedRoute: String?,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayCarryOut(webUser, id)) return NO_PERMISSION
        // Never a silent redirect: a refused start says why (the page fetches with redirect "manual", so the flash
        // message waits for the reload that follows).
        val request = when (val start = deployRequestService.startTransfer(id, confirmedPaths, confirmedMode, confirmedRoute)) {
            is DeployRequestService.TransferStart.Refused -> {
                redirectAttributes.addFlashAttribute("error", messages.get(start.reason))
                return "redirect:/deploy"
            }
            is DeployRequestService.TransferStart.Started -> start.request
        }
        deployTransferSseService.reset(id)

        inBackground(id, onFailure = { e ->
            logger.error("Deploy transfer for request {} failed: {}", id, e.message, e)
            deployRequestService.failTransfer(id, e.message ?: StoredText.of("js.deploy.log.unknown-error"))
        }) {
            val result = deployTransferService.transferAll(
                request,
                progressEmit = { line -> deployTransferSseService.emit(id, "progress", line) },
                percentEmit = { percent -> deployTransferSseService.emitPercent(id, percent) },
            )
            if (result.outcome == TransferOutcome.SUCCESS) {
                deployRequestService.markDeployed(id, webUser, result.backupDir, result.log, result.targetLocation)
                markConfigPublished(request)
                planeDeploySyncService.onDeployed(id)
                deployTransferSseService.emit(id, "done", "SUCCESS")
            } else {
                deployRequestService.failTransfer(id, result.log)
                deployTransferSseService.emit(id, "done", "FAILED")
            }
        }

        return "redirect:/deploy"
    }

    @PostMapping("/{id}/rollback")
    fun rollback(authentication: Authentication, @PathVariable id: Long): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayCarryOut(webUser, id)) return NO_PERMISSION
        val request = deployRequestService.startRollback(id) ?: return "redirect:/deploy"
        deployTransferSseService.reset(id)

        inBackground(id, onFailure = { e ->
            logger.error("Rollback for request {} failed: {}", id, e.message, e)
            deployRequestService.failRollback(id, "ERROR: " + (e.message ?: StoredText.of("js.deploy.log.unknown-error")))
        }) {
            val result = deployTransferService.rollback(request) { line ->
                deployTransferSseService.emit(id, "progress", line)
            }
            if (result.outcome == TransferOutcome.SUCCESS) {
                deployRequestService.markRolledBack(id, webUser, result.log)
                planeDeploySyncService.onRolledBack(id)
                deployTransferSseService.emit(id, "done", "SUCCESS")
            } else {
                deployRequestService.failRollback(id, result.log)
                deployTransferSseService.emit(id, "done", "FAILED")
            }
        }

        return "redirect:/deploy"
    }

    @GetMapping("/{id}/progress", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun progress(authentication: Authentication, @PathVariable id: Long, response: HttpServletResponse): SseEmitter {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        // Refused before the stream opens: a plain 403 instead of an emitter that ends with an error (500).
        if (!webUser.permissions.canManageDeployRequests) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        response.disableProxyBuffering()
        response.setHeader("Cache-Control", "no-cache")
        return deployTransferSseService.subscribe(id, deployRequestService.isRunning(id))
    }

    /**
     * Runs a transfer or rollback on its own thread, the page follows it over `/progress`. A failure is recorded
     * by [onFailure] and ends the stream with `done:FAILED`; the stream is always completed.
     */
    private fun inBackground(id: Long, onFailure: (Exception) -> Unit, work: () -> Unit) {
        Thread {
            try {
                work()
            } catch (e: Exception) {
                onFailure(e)
                deployTransferSseService.emit(id, "progress", "ERROR: ${e.message}")
                deployTransferSseService.emit(id, "done", "FAILED")
            } finally {
                deployTransferSseService.complete(id)
            }
        }.start()
    }
}
