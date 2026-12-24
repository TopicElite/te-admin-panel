package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.enums.ChangelogCategory
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.database.ChangelogEntryService
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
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
 * Changelog via token (`docs/api.md`):
 * - `changelog-entries` (`changelog:entries`, right `canManageDeployRequests`): open lines of the Discord changelog
 *   as in the "send changelog" overlay — read, create without a request, edit, drop. **Sending** is not possible
 *   via token.
 * - `panel-changelog` (`panel-changelog:write`, administrators only): entries under `/changelog` like
 *   `ChangelogController`; the database assigns the ID. Writes touch only the base text, `translations` are read-only.
 */
@RestController
@RequestMapping("/api/v1")
class ApiV1ChangelogController(
    private val changelogEntryService: ChangelogEntryService,
    private val changelogRepository: ChangelogRepository,
    private val webUserRepository: WebUserRepository,
) {
    private val log = LoggerFactory.getLogger(ApiV1ChangelogController::class.java)

    @Transactional
    @GetMapping("/changelog-entries")
    fun entries(authentication: Authentication): Map<String, Any?> {
        requireManage(ApiV1.principal(authentication))
        changelogEntryService.backfill()
        val ready = changelogEntryService.ready()
        val duplicates = changelogEntryService.duplicates(ready)
        return linkedMapOf("count" to ready.size, "entries" to ready.map { entryDto(it, it.id in duplicates) })
    }

    @Transactional
    @PostMapping("/changelog-entries")
    fun createEntry(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireManage(principal)
        ApiV1.rejectUnknown(body, ENTRY_CREATE_FIELDS)
        val text = ApiV1.changelogText(body, "text", required = true)!!
        val category = ApiV1.enumValue<DeployCategory>(body, "category", required = true)!!
        val changeType = ApiV1.enumValue<DeployChangeType>(body, "changeType", required = true)!!
        val internal = ApiV1.bool(body, "internal") ?: false
        val tickets = ApiV1.planeTickets(body, "tickets") ?: emptySet()
        val saved = changelogEntryService.createManual(
            text, category, changeType, ApiV1.visibility(internal),
            tickets, username(principal),
        )
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): changelog line {} created", principal.tokenId, principal.displayPrefix, saved.id)
        ResponseEntity.status(HttpStatus.CREATED).body(entryDto(saved))
    }

    @Transactional
    @PatchMapping("/changelog-entries/{id}")
    fun updateEntry(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireManage(principal)
        ApiV1.target(request, id)
        ApiV1.rejectUnknown(body, ENTRY_UPDATE_FIELDS)
        if (body.isEmpty()) throw ApiRequestException(400, "EMPTY_BODY", "Nothing to change. Allowed: ${ENTRY_UPDATE_FIELDS.sorted().joinToString(", ")}")
        val entry = openEntry(id)
        val saved = changelogEntryService.update(
            entry,
            ApiV1.changelogText(body, "text", required = false, previous = entry.text),
            ApiV1.bool(body, "internal")?.let(ApiV1::visibility),
            ApiV1.enumValue<DeployCategory>(body, "category", required = false),
            ApiV1.enumValue<DeployChangeType>(body, "changeType", required = false),
        )
        log.info("API token {} ({}): changelog line {} changed", principal.tokenId, principal.displayPrefix, id)
        entryDto(saved)
    }

    /** Like "×" in the overlay: deleted without a request, set to DROPPED with one. */
    @Transactional
    @DeleteMapping("/changelog-entries/{id}")
    fun dropEntry(authentication: Authentication, @PathVariable id: Long, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireManage(principal)
            ApiV1.target(request, id)
            changelogEntryService.drop(openEntry(id))
            log.info("API token {} ({}): changelog line {} discarded", principal.tokenId, principal.displayPrefix, id)
            linkedMapOf("id" to id, "dropped" to true)
        }

    @GetMapping("/panel-changelog")
    fun panelChangelog(authentication: Authentication, @RequestParam(defaultValue = "20") limit: Int): Map<String, Any?> {
        requireAdmin(ApiV1.principal(authentication))
        val entries = changelogRepository.findAllByOrderByCreatedAtDescIdDesc().take(limit.coerceIn(1, 200))
        return linkedMapOf("count" to entries.size, "entries" to entries.map { panelDto(it) })
    }

    @PostMapping("/panel-changelog")
    fun createPanelChangelog(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireAdmin(principal)
        ApiV1.rejectUnknown(body, PANEL_FIELDS)
        val title = panelTitle(body, required = true)!!
        val version = panelVersion(body) ?: ""
        val text = panelBody(body, required = true)!!
        val category = ApiV1.enumValue<ChangelogCategory>(body, "category", required = true)!!
        // Idempotent: a second run creates no duplicates
        changelogRepository.findAllByOrderByCreatedAtDescIdDesc().firstOrNull { it.version == version && it.title == title }?.let {
            throw ApiRequestException(409, "DUPLICATE", "There already is an entry “$title” for version “$version” (ID ${it.id}).",
                mapOf("id" to it.id))
        }
        val saved = changelogRepository.save(
            Changelog(title = title, category = category, version = version, body = text, authorName = username(principal))
        )
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): Panel changelog {} created ({})", principal.tokenId, principal.displayPrefix, saved.id, version)
        ResponseEntity.status(HttpStatus.CREATED).body(panelDto(saved))
    }

    @PatchMapping("/panel-changelog/{id}")
    fun updatePanelChangelog(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireAdmin(principal)
        ApiV1.target(request, id)
        ApiV1.rejectUnknown(body, PANEL_FIELDS)
        if (body.isEmpty()) throw ApiRequestException(400, "EMPTY_BODY", "Nothing to change. Allowed: ${PANEL_FIELDS.sorted().joinToString(", ")}")
        val entry = changelogRepository.findById(id).orElse(null)
            ?: throw ApiRequestException(404, "NOT_FOUND", "There is no changelog entry with this ID.")
        panelTitle(body, required = false)?.let { entry.title = it }
        if (body.containsKey("version")) entry.version = panelVersion(body) ?: ""
        panelBody(body, required = false)?.let { entry.body = it }
        ApiV1.enumValue<ChangelogCategory>(body, "category", required = false)?.let { entry.category = it }
        val saved = changelogRepository.save(entry)
        log.info("API token {} ({}): Panel changelog {} changed", principal.tokenId, principal.displayPrefix, id)
        panelDto(saved)
    }

    @DeleteMapping("/panel-changelog/{id}")
    fun deletePanelChangelog(authentication: Authentication, @PathVariable id: Long, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireAdmin(principal)
            ApiV1.target(request, id)
            if (!changelogRepository.existsById(id)) throw ApiRequestException(404, "NOT_FOUND", "There is no changelog entry with this ID.")
            changelogRepository.deleteById(id)
            log.info("API token {} ({}): Panel changelog {} deleted", principal.tokenId, principal.displayPrefix, id)
            linkedMapOf("id" to id, "deleted" to true)
        }

    /** Second guard besides the scope rule: exactly the browser's right. */
    private fun requireManage(principal: ApiPrincipal) =
        ApiV1.requireRight(principal, "Manage deploy requests") { it.canManageDeployRequests }

    private fun requireAdmin(principal: ApiPrincipal) {
        if (!principal.administrator) throw ApiRequestException(403, "NO_PERMISSION", "Only administrators maintain the panel changelog.")
    }

    private fun openEntry(id: Long): ChangelogEntry {
        val entry = changelogEntryService.get(id) ?: throw ApiRequestException(404, "NOT_FOUND", "There is no changelog line with this ID.")
        if (entry.status != ChangelogEntryStatus.READY) {
            throw ApiRequestException(409, "NOT_OPEN", "The line is no longer open (status ${entry.status.name}).")
        }
        return entry
    }

    /** Name as in the browser (`webUser.user.username`) so entries appear under the same name. */
    private fun username(principal: ApiPrincipal): String =
        webUserRepository.findById(principal.webUserId).map { it.user.username }.orElse(principal.username)

    private fun panelTitle(body: Map<String, Any?>, required: Boolean): String? =
        ApiV1.limited("title", ApiV1.text(body, "title", required), MAX_TITLE)

    private fun panelBody(body: Map<String, Any?>, required: Boolean): String? =
        ApiV1.limited("body", ApiV1.text(body, "body", required), MAX_BODY)

    private fun panelVersion(body: Map<String, Any?>): String? =
        ApiV1.limited("version", ApiV1.text(body, "version", required = false), MAX_VERSION)

    private fun entryDto(e: ChangelogEntry, duplicate: Boolean = false): Map<String, Any?> = linkedMapOf(
        "id" to e.id,
        "text" to e.text,
        "points" to ChangelogLines.points(e.text),
        "category" to e.category.name,
        "changeType" to e.changeType.name,
        "internal" to (e.visibility == ChangelogVisibility.INTERNAL),
        "status" to e.status.name,
        "tickets" to e.tickets,
        "deployRequestId" to e.deployRequestId,
        "duplicate" to duplicate,
        "createdAt" to ApiV1.iso(e.createdAt),
    )

    private fun panelDto(c: Changelog): Map<String, Any?> = linkedMapOf(
        "id" to c.id,
        "title" to c.title,
        "category" to c.category.name,
        "version" to c.version,
        "body" to c.body,
        "translations" to c.translations.toSortedMap().mapValues { (_, t) -> linkedMapOf("title" to t.title, "body" to t.body) },
        "authorName" to c.authorName,
        "createdAt" to ApiV1.iso(c.createdAt),
    )

    companion object {
        const val MAX_TITLE = 200
        const val MAX_BODY = 5000
        const val MAX_VERSION = 40
        val ENTRY_CREATE_FIELDS = setOf("text", "category", "changeType", "internal", "tickets")
        val ENTRY_UPDATE_FIELDS = setOf("text", "category", "changeType", "internal")
        val PANEL_FIELDS = setOf("title", "category", "version", "body")
    }
}
