package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.i18n.UiMessage
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.discord.services.SentEmbedService
import de.topicelite.admin_panel.entities.ChangelogEntry
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ChangelogEntryStatus
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.services.database.ChangelogEntryService
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.deploy.DeployTransferService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import de.topicelite.admin_panel.services.plane.PlaneIssueSearchService
import de.topicelite.admin_panel.services.roadmap.RoadmapService
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/deploy")
class DeployApiController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val deployRequestService: DeployRequestService,
    private val deployTransferService: DeployTransferService,
    private val deployRoutes: DeployRoutes,
    private val embedBuilderService: EmbedBuilderService,
    private val sentEmbedService: SentEmbedService,
    private val discordBindingService: DiscordBindingService,
    private val discordTemplateService: DiscordTemplateService,
    private val planeIssueSearchService: PlaneIssueSearchService,
    private val planeDeploySyncService: PlaneDeploySyncService,
    private val roadmapService: RoadmapService,
    private val changelogEntryService: ChangelogEntryService,
    private val messages: PanelMessages,
    private val systemTexts: SystemTexts,
) {

    private val logger = LoggerFactory.getLogger(DeployApiController::class.java)

    /** File tree of one server, for the file browser of the form: the source, or the target for "delete only". */
    @GetMapping("/browse")
    fun browse(
        authentication: Authentication,
        @RequestParam(defaultValue = "") server: String,
        @RequestParam(defaultValue = "") path: String,
    ): ResponseEntity<Any> {
        creator(authentication) ?: return forbidden()
        val key = ServerKey.parse(server) ?: return badRequest(messages.get("deploy.browse.server-missing"))
        // A valid key without reachable files: the form shows "no file access" for 503.
        val gameServer = deployRoutes.find(key) ?: return ResponseEntity.status(503).build()
        return try {
            ResponseEntity.ok(deployTransferService.browse(gameServer, path))
        } catch (e: SecurityException) {
            ResponseEntity.status(403).build()
        } catch (e: Exception) {
            logger.warn("Deploy browse on {} failed for path '{}': {}", gameServer.key, path, e.message)
            ResponseEntity.status(502).build()
        }
    }

    @GetMapping("/plane/search")
    fun planeSearch(
        authentication: Authentication,
        @RequestParam(defaultValue = "") q: String,
    ): ResponseEntity<List<PlaneIssueSearchService.TicketHit>> {
        creator(authentication) ?: return forbidden()
        if (!planeDeploySyncService.enabled()) return ResponseEntity.status(409).build()
        if (q.trim().length < PlaneIssueSearchService.MIN_QUERY_LENGTH) return ResponseEntity.ok(emptyList())
        return try {
            ResponseEntity.ok(planeIssueSearchService.search(q.take(MAX_SEARCH_LENGTH)))
        } catch (e: Exception) {
            logger.warn("Plane ticket search failed: {}", e.message)
            ResponseEntity.status(424).build()
        }
    }

    @PostMapping("/plane/suggest")
    fun planeSuggest(
        authentication: Authentication,
        @RequestBody body: PlaneSuggestRequest,
    ): ResponseEntity<List<PlaneIssueSearchService.TicketHit>> {
        creator(authentication) ?: return forbidden()
        if (!planeDeploySyncService.enabled()) return ResponseEntity.ok(emptyList())
        return try {
            ResponseEntity.ok(planeIssueSearchService.suggest(body.text.take(MAX_SUGGEST_TEXT), body.paths.take(MAX_SUGGEST_PATHS), body.exclude.toSet()))
        } catch (e: Exception) {
            logger.warn("Plane ticket suggestion failed: {}", e.message)
            ResponseEntity.ok(emptyList())
        }
    }

    @GetMapping("/counts/pending")
    fun getPendingCount(authentication: Authentication): ResponseEntity<CountResponse> {
        manager(authentication) ?: return forbidden()
        return ResponseEntity.ok(CountResponse(deployRequestService.countPending(), changelogEntryService.countReady()))
    }

    @Transactional
    @GetMapping("/changelog/preview")
    fun getChangelogPreview(authentication: Authentication): ResponseEntity<ChangelogPreviewResponse> {
        manager(authentication) ?: throw ResponseStatusException(HttpStatus.FORBIDDEN)
        changelogEntryService.backfill()
        val entries = changelogEntryService.ready()
        val duplicates = changelogEntryService.duplicates(entries)
        return ResponseEntity.ok(
            ChangelogPreviewResponse(
                changelogTemplate(),
                deployRequestService.buildChangelogTextFromEntries(entries),
                entries.map { toDto(it, it.id in duplicates) },
            )
        )
    }

    private fun toDto(e: ChangelogEntry, duplicate: Boolean = false) = ChangelogEntryDto(
        id = e.id!!,
        category = e.category.name,
        categoryEmoji = e.category.emoji,
        categoryName = messages.get(UiMessage(e.category.labelKey)),
        changeType = e.changeType.name,
        changeTypeEmoji = e.changeType.emoji,
        changeTypeName = messages.get(UiMessage(e.changeType.labelKey)),
        text = e.text,
        internal = e.visibility == ChangelogVisibility.INTERNAL,
        duplicate = duplicate,
        deployRequestId = e.deployRequestId,
        tickets = e.tickets,
    )

    @Transactional
    @PostMapping("/changelog/entries/{id}")
    fun updateEntry(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: EntryUpdateRequest,
    ): ResponseEntity<Any> {
        manager(authentication) ?: return forbidden()
        val entry = changelogEntryService.get(id) ?: return ResponseEntity.status(404).build()
        if (entry.status != ChangelogEntryStatus.READY) {
            return ResponseEntity.status(409).body(mapOf("error" to messages.get("deploy.changelog.entry-closed")))
        }
        if (body.drop == true) {
            changelogEntryService.drop(entry)
            return ResponseEntity.ok(mapOf("status" to "dropped"))
        }
        if (body.text != null) ChangelogLines.problemMessage(body.text, entry.text)?.let { return badRequest(messages.get(it)) }
        val saved = changelogEntryService.update(
            entry, body.text,
            body.internal?.let(::visibility),
            body.category?.let { enumOrNull<DeployCategory>(it) },
            body.changeType?.let { enumOrNull<DeployChangeType>(it) },
        )
        return ResponseEntity.ok(toDto(saved))
    }

    @Transactional
    @PostMapping("/changelog/entries")
    fun createEntry(authentication: Authentication, @RequestBody body: EntryCreateRequest): ResponseEntity<Any> {
        val webUser = manager(authentication) ?: return forbidden()
        ChangelogLines.problemMessage(body.text)?.let { return badRequest(messages.get(it)) }
        val category = enumOrNull<DeployCategory>(body.category)
            ?: return badRequest(messages.get("deploy.changelog.unknown-category"))
        val changeType = enumOrNull<DeployChangeType>(body.changeType)
            ?: return badRequest(messages.get("deploy.changelog.unknown-change-type"))
        val saved = changelogEntryService.createManual(
            body.text, category, changeType,
            visibility(body.internal == true),
            PlaneDeploySyncService.parseKeys(body.tickets), webUser.user.username,
        )
        return ResponseEntity.ok(toDto(saved))
    }

    @Transactional
    @PostMapping("/changelog/publish")
    fun publishChangelog(
        authentication: Authentication,
        @RequestBody body: PublishChangelogRequest,
    ): ResponseEntity<Map<String, String>> {
        val webUser = manager(authentication) ?: return forbidden()
        // Never answer with 5xx: a reverse proxy like Cloudflare replaces it with its own error page and the
        // JSON reason never reaches the page.
        val changelogChannel = discordBindingService.textChannel(ChannelBindingEvent.CHANGELOG)
            ?: return ResponseEntity.status(422).body(mapOf("error" to messages.get("deploy.changelog.no-channel")))
        // Marked as published only after a successful send; otherwise the lines would leave the preview
        // although nothing arrived in Discord.
        return when (val result = embedBuilderService.sendEmbedDirectSplit(changelogChannel, body.payloadJson)) {
            is EmbedBuilderService.SplitSendResult.Rejected ->
                ResponseEntity.status(if (result.status >= 500) 422 else result.status).body(mapOf("error" to messages.get(result.error)))
            is EmbedBuilderService.SplitSendResult.Sent -> ResponseEntity.ok(recordPublished(result, body.entryIds, webUser))
        }
    }

    private fun recordPublished(result: EmbedBuilderService.SplitSendResult.Sent, entryIds: List<Long>, webUser: WebUser): Map<String, String> {
        val recorded = result.parts.map { part ->
            sentEmbedService.record(
                message = part.message,
                channel = part.channel,
                payload = part.payload,
                source = SentEmbedSource.DEPLOY_CHANGELOG,
                createdBy = webUser,
            )
        }
        val first = result.parts.first().message
        val tickets = changelogEntryService.markPublished(
            entryIds, recorded.mapNotNull { it.id }, first.idLong, webUser.user.username,
        )
        roadmapService.markChangelogSent(tickets)
        return mapOf(
            "status" to "ok",
            "sentEmbedId" to recorded.first().id.toString(),
            "messageUrl" to first.jumpUrl,
            "parts" to result.parts.size.toString(),
        )
    }

    private fun manager(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.permissions.canManageDeployRequests }

    private fun creator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.permissions.canCreateDeployRequest }

    private fun <T : Any> forbidden(): ResponseEntity<T> = ResponseEntity.status(403).build()

    private fun badRequest(error: String): ResponseEntity<Any> = ResponseEntity.status(400).body(mapOf("error" to error))

    private fun visibility(internal: Boolean) = if (internal) ChangelogVisibility.INTERNAL else ChangelogVisibility.PUBLIC

    private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? = runCatching { enumValueOf<E>(name) }.getOrNull()

    companion object {
        private const val MAX_SEARCH_LENGTH = 100
        private const val MAX_SUGGEST_TEXT = 500
        private const val MAX_SUGGEST_PATHS = 50
    }

    data class CountResponse(val pending: Long, val deployed: Long)

    data class ChangelogPreviewResponse(
        val template: ChangelogTemplateDto,
        val changelogText: String,
        val entries: List<ChangelogEntryDto>,
    )

    /** The changelog template filled for now; the page puts the lines between [headline] and [footer]. */
    data class ChangelogTemplateDto(
        val headline: String,
        val color: String,
        val thumbnailUrl: String?,
        val footer: String,
    )

    private fun changelogTemplate(): ChangelogTemplateDto {
        val message = discordTemplateService.render(DiscordMessageKind.CHANGELOG, mapOf(
            "changelog.date" to deployRequestService.changelogDate(
                systemTexts.get(UiMessage("deploy.changelog.date-pattern")), systemTexts.language().locale),
            "ping" to discordBindingService.mention(RoleBindingPurpose.CHANGELOG_PING),
        ))
        return ChangelogTemplateDto(message.headline(), "#%06x".format(message.color), message.thumbnailUrl, message.footer)
    }

    data class ChangelogEntryDto(
        val id: Long,
        val category: String,
        val categoryEmoji: String,
        val categoryName: String,
        val changeType: String,
        val changeTypeEmoji: String,
        val changeTypeName: String,
        val text: String,
        val internal: Boolean,
        val duplicate: Boolean,
        val deployRequestId: Long?,
        val tickets: List<String>,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EntryUpdateRequest(
        val text: String? = null,
        val internal: Boolean? = null,
        val category: String? = null,
        val changeType: String? = null,
        val drop: Boolean? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EntryCreateRequest(
        val text: String = "",
        val category: String = "",
        val changeType: String = "",
        val internal: Boolean? = null,
        val tickets: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class PlaneSuggestRequest(
        val text: String = "",
        val paths: List<String> = emptyList(),
        val exclude: List<String> = emptyList(),
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class PublishChangelogRequest(
        val payloadJson: String = "{}",
        val entryIds: List<Long> = emptyList(),
    )
}
