package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.files.UnsafePathException
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiChanges
import de.topicelite.admin_panel.services.apitoken.ApiErrors
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.deploy.DeployPaths
import de.topicelite.admin_panel.services.deploy.DeployRoute
import de.topicelite.admin_panel.services.deploy.DeployRouteException
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.services.deploy.DeployTransferService
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Personal API tokens, deploy part (`docs/api.md`): own identity, create a deploy request, read own
 * requests, edit/withdraw own pending ones, file tree on the test server. Authentication and scopes are
 * checked by `SecurityConfig.apiSecurityFilterChain` — this controller only gets requests with a valid
 * token and matching scope.
 *
 * ⚠️ No `DiscordOAuth2Service.getWebUser`: it only knows browser sessions. The owner comes from
 * [ApiPrincipal] and is loaded fresh here.
 *
 * Deliberately **absent**: approve, transfer, check off, rollback, send changelog.
 */
@RestController
@RequestMapping("/api/v1")
class ApiV1Controller(
    private val deployRequestService: DeployRequestService,
    private val deployRequestRepository: DeployRequestRepository,
    private val deployTransferService: DeployTransferService,
    private val deployRoutes: DeployRoutes,
    private val notificationService: NotificationService,
    private val planeDeploySyncService: PlaneDeploySyncService,
    private val webUserRepository: WebUserRepository,
    private val rateLimiter: ApiTokenRateLimiter,
    private val mainConfig: MainConfig,
) {
    private val log = LoggerFactory.getLogger(ApiV1Controller::class.java)
    private val limits = ApiDeployRequestLimits(rateLimiter, deployRequestRepository)

    @GetMapping("/me")
    fun me(authentication: Authentication): Map<String, Any?> {
        val principal = principal(authentication)
        return linkedMapOf(
            "user" to principal.username,
            "token" to mapOf("name" to principal.tokenName, "prefix" to principal.displayPrefix),
            "scopes" to principal.scopes.map { it.key }.sorted(),
            "expiresAt" to ApiV1.iso(principal.expiresAt),
            "api" to linkedMapOf(
                "revision" to ApiChanges.REVISION,
                "latestChange" to ApiChanges.dto(ApiChanges.CHANGES.last()),
                "changesUrl" to "/api/v1/changes?since=<revision you know>",
                "hint" to "If you know an older revision than this one, GET /api/v1/changes?since=<revision> lists everything new.",
            ),
        )
    }

    /** API changes after [since] (`ApiChanges`). Without `since`, all. */
    @GetMapping("/changes")
    fun changes(authentication: Authentication, @RequestParam(required = false, defaultValue = "0") since: Int): Map<String, Any?> {
        principal(authentication)
        return linkedMapOf(
            "revision" to ApiChanges.REVISION,
            "since" to since,
            "changes" to ApiChanges.since(since).map { ApiChanges.dto(it) },
        )
    }

    @PostMapping("/deploy-requests")
    fun create(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> {
        val principal = principal(authentication)
        return ApiV1.logged(request) {
            val input = parseCreate(body)
            DeployPaths.problemMessage(input.filePaths)?.let {
                throw ApiRequestException(422, "INVALID_PATHS", ApiErrors.text(it))
            }
            val route = route(input.sourceServer, input.targetServer)
            limits.check(principal, "new requests")
            // In the browser the file browser prevents this; a wrong path would otherwise only show at the transfer.
            checkOnSource(principal, route.source!!, input.filePaths)

            val saved = deployRequestService.createRequest(
                filePaths = input.filePaths,
                changelogMessage = input.changelogMessage,
                devNote = input.devNote,
                category = input.category,
                changeType = input.changeType,
                createdBy = ApiV1.owner(webUserRepository, principal),
                route = route,
                transferMode = input.transferMode,
                planeTickets = input.planeTickets,
                visibility = ApiV1.visibility(input.changelogInternal),
                createdViaTokenId = principal.tokenId,
            )
            ApiV1.target(request, saved.id)
            log.info("API token {} ({}): deploy request {} created for WebUser {}",
                principal.tokenId, principal.displayPrefix, saved.id, principal.webUserId)
            announceCreated(saved)

            ResponseEntity.status(HttpStatus.CREATED).body<Map<String, Any?>>(
                linkedMapOf(
                    "id" to saved.id,
                    "status" to saved.status.name,
                    "pathsChecked" to true,
                    "panelUrl" to ApiV1.deployPageUrl(mainConfig),
                    "request" to dto(saved),
                )
            )
        }
    }

    /** Afterwards, as in the browser: a failure here must not report the created request as failed. */
    private fun announceCreated(saved: DeployRequest) {
        runCatching { notificationService.sendDeployRequestNotification(saved) }
            .onFailure { log.warn("Deploy request {}: Discord notification failed: {}", saved.id, it.message) }
        runCatching { planeDeploySyncService.onCreated(saved) }
            .onFailure { log.warn("Deploy request {}: Plane sync failed: {}", saved.id, it.message) }
    }

    @GetMapping("/deploy-requests")
    fun list(authentication: Authentication, @RequestParam(required = false) status: String?): Map<String, Any?> {
        val principal = principal(authentication)
        val requests = if (status.isNullOrBlank()) {
            deployRequestRepository.findTop50ByCreatedBy_IdOrderByCreatedAtDesc(principal.webUserId)
        } else {
            val parsed = DeployRequestStatus.entries.firstOrNull { it.name.equals(status.trim(), ignoreCase = true) }
                ?: throw ApiRequestException(400, "INVALID_STATUS",
                    "Unknown status. Allowed: ${DeployRequestStatus.entries.joinToString(", ") { it.name }}")
            deployRequestRepository.findTop50ByCreatedBy_IdAndStatusOrderByCreatedAtDesc(principal.webUserId, parsed)
        }
        return linkedMapOf("count" to requests.size, "requests" to requests.map { dto(it) })
    }

    @GetMapping("/deploy-requests/{id}")
    fun get(authentication: Authentication, @PathVariable id: Long): Map<String, Any?> {
        val principal = principal(authentication)
        val request = deployRequestRepository.findById(id).orElse(null)
        // Foreign request = 404, not 403: otherwise the answer would reveal that the ID exists
        if (request == null || request.createdBy.id != principal.webUserId) {
            throw ApiRequestException(404, "NOT_FOUND", "You have no deploy request with this ID.")
        }
        return dto(request)
    }

    /**
     * Edits an own **PENDING** request (`deploy:edit`). Only sent fields change. As in the browser via
     * `findOwnedPending` → `updateRequest` → `PlaneDeploySyncService.onEdited`. Admins may edit foreign
     * requests in the browser, deliberately not via the API.
     */
    @PatchMapping("/deploy-requests/{id}")
    fun edit(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = principal(authentication)
        ApiV1.target(request, id)
        val existing = ownPending(principal, id)
        val input = parseEdit(body, existing)
        val routeChanged = input.sourceServer != null || input.targetServer != null
        if ((input.pathsChanged || routeChanged) && existing.transferMode == DeployTransferMode.DELETE_ONLY) {
            throw ApiRequestException(409, "DELETE_ONLY_IN_BROWSER", "Change the paths and servers of a deletion request in the panel.")
        }
        val route = if (routeChanged) {
            route(input.sourceServer ?: existing.sourceServer?.key, input.targetServer ?: existing.targetServer?.key)
        } else null
        if (input.pathsChanged || routeChanged) {
            DeployPaths.problemMessage(input.filePaths)?.let { throw ApiRequestException(422, "INVALID_PATHS", ApiErrors.text(it)) }
            val source = route?.source ?: existing.sourceServer
                ?: throw ApiRequestException(422, "UNKNOWN_SERVER", "The source server of the request is no longer set up.")
            checkOnSource(principal, source, input.filePaths)
        }
        val ticketsBefore = existing.planeTickets.toSet()
        val saved = deployRequestService.updateRequest(
            existing, input.filePaths, input.changelogMessage, input.devNote, input.category, input.changeType,
            input.transferMode, input.planeTickets,
            ApiV1.visibility(input.changelogInternal),
            route,
        )
        runCatching { planeDeploySyncService.onEdited(saved, ticketsBefore) }
            .onFailure { log.warn("Deploy request {}: Plane sync failed: {}", id, it.message) }
        log.info("API token {} ({}): deploy request {} updated", principal.tokenId, principal.displayPrefix, id)
        dto(saved)
    }

    /** Withdraws an own **PENDING** request (`deploy:edit`), like "Withdraw" in the browser. */
    @DeleteMapping("/deploy-requests/{id}")
    fun withdraw(authentication: Authentication, @PathVariable id: Long, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = principal(authentication)
            ApiV1.target(request, id)
            val existing = ownPending(principal, id)
            val tickets = existing.planeTickets.toSet()
            deployRequestService.withdraw(existing)
            runCatching { planeDeploySyncService.onWithdrawn(id, tickets) }
                .onFailure { log.warn("Deploy request {}: Plane sync failed: {}", id, it.message) }
            log.info("API token {} ({}): deploy request {} withdrawn", principal.tokenId, principal.displayPrefix, id)
            linkedMapOf("id" to id, "withdrawn" to true)
        }

    /** Test servers a request may take its files from, and every possible target (`deploy:create` or `deploy:browse`). */
    @GetMapping("/deploy-servers")
    fun deployServers(authentication: Authentication): Map<String, Any?> {
        principal(authentication)
        val candidates = deployRoutes.candidates()
        return linkedMapOf(
            "sources" to candidates.filter { it.kind == GameServerKind.TEST }.map(::serverDto),
            "targets" to candidates.map(::serverDto),
            "defaultSource" to deployRoutes.defaultSource()?.takeIf { it.kind == GameServerKind.TEST }?.key,
            "defaultTarget" to deployRoutes.defaultTarget()?.key,
        )
    }

    /**
     * Folders under `resources/` on a test server (`deploy:browse`), like the file browser when creating.
     * Without `server` the default source server. Every call may be an SSH call, hence its own limit.
     */
    @GetMapping("/dev-files")
    fun devFiles(
        authentication: Authentication,
        @RequestParam(defaultValue = "") path: String,
        @RequestParam(required = false) server: String?,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = principal(authentication)
        val source = sourceServer(server)
        rateLimiter.tryAcquire("browse:${principal.tokenId}", BROWSE_PER_MINUTE, ApiV1.MINUTE_SECONDS)?.let { retry ->
            throw ApiV1.rateLimited(retry, "At most $BROWSE_PER_MINUTE folder listings per minute. Try again in $retry s.")
        }
        val result = try {
            deployTransferService.browse(source, path.trim())
        } catch (_: SecurityException) {
            throw ApiRequestException(400, "INVALID_PATH", "The path is outside of resources/.")
        } catch (e: Exception) {
            log.warn("API token {}: dev file tree for '{}' failed: {}", principal.tokenId, path, e.message)
            throw ApiRequestException(422, "DEV_CHECK_FAILED", "The test server could not be reached. Try again later.")
        }
        linkedMapOf(
            "server" to source.key,
            "path" to result.currentPath,
            "entries" to result.entries.map { linkedMapOf("name" to it.name, "directory" to it.directory, "path" to it.path) },
        )
    }

    private fun ownPending(principal: ApiPrincipal, id: Long): DeployRequest {
        deployRequestService.findOwnedPending(id, ApiV1.owner(webUserRepository, principal))?.let { return it }
        val other = deployRequestRepository.findById(id).orElse(null)
        // Foreign request = 404 as when reading; own but already approved = 409
        if (other == null || other.createdBy.id != principal.webUserId) {
            throw ApiRequestException(404, "NOT_FOUND", "You have no deploy request with this ID.")
        }
        throw ApiRequestException(409, "NOT_PENDING",
            "The request is no longer open (status ${other.status.name}) and cannot be changed any more.")
    }

    /** Over the API the source is always a test server: a token never reads from a live server. */
    private fun route(sourceKey: String?, targetKey: String?): DeployRoute {
        val source = sourceServer(sourceKey)
        return try {
            deployRoutes.resolve(source.key, targetKey, DeployTransferMode.COPY)
        } catch (e: DeployRouteException) {
            throw ApiRequestException(422, "UNKNOWN_SERVER", ApiErrors.text(e.ui))
        }
    }

    private fun sourceServer(key: String?): GameServer {
        val server = if (key.isNullOrBlank()) deployRoutes.defaultSource() else deployRoutes.find(ServerKey.parse(key))
        if (server == null || server.kind != GameServerKind.TEST) {
            throw ApiRequestException(422, "UNKNOWN_SERVER",
                "No test server with file access ${key?.let { "is called “$it”" } ?: "is preset"}. List: GET /api/v1/deploy-servers.")
        }
        return server
    }

    private fun serverDto(server: GameServer): Map<String, Any?> =
        linkedMapOf("key" to server.key, "name" to server.name, "kind" to server.kind.name)

    private fun checkOnSource(principal: ApiPrincipal, source: GameServer, filePaths: String) {
        val missing = try {
            deployTransferService.missingOn(source, filePaths)
        } catch (e: UnsafePathException) {
            throw ApiRequestException(422, "PATHS_OUTSIDE_RESOURCES", "A path is absolute or leads out of resources/.")
        } catch (e: SecurityException) {
            throw ApiRequestException(422, "PATHS_OUTSIDE_RESOURCES", e.message ?: "A path leads out of resources/ through a symlink.")
        } catch (e: Exception) {
            log.warn("API token {}: path check on {} failed: {}", principal.tokenId, source.key, e.message)
            throw ApiRequestException(422, "DEV_CHECK_FAILED", "The paths could not be checked on ${source.name}. Try again later.")
        }
        if (missing.isNotEmpty()) {
            throw ApiRequestException(422, "PATHS_NOT_ON_DEV",
                "These paths do not exist on ${source.name} (relative to resources/).", mapOf("missing" to missing))
        }
    }

    /** The body of `POST /deploy-requests`, see [ApiV1DeployRequestJson.parseCreate]. */
    internal fun parseCreate(body: Map<String, Any?>): ApiV1DeployRequestJson.CreateInput = ApiV1DeployRequestJson.parseCreate(body)

    /** The body of `PATCH /deploy-requests/{id}`, see [ApiV1DeployRequestJson.parseEdit]. */
    internal fun parseEdit(body: Map<String, Any?>, existing: DeployRequest): ApiV1DeployRequestJson.EditInput =
        ApiV1DeployRequestJson.parseEdit(body, existing)

    private fun dto(request: DeployRequest): Map<String, Any?> = ApiV1DeployRequestJson.dto(request)

    private fun principal(authentication: Authentication): ApiPrincipal = ApiV1.principal(authentication)

    companion object {
        const val BROWSE_PER_MINUTE = 20
    }
}
