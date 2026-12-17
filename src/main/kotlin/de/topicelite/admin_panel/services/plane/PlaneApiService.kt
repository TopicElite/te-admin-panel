package de.topicelite.admin_panel.services.plane

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.settings.PlaneSettings
import de.topicelite.admin_panel.settings.SettingChangedEvent
import org.springframework.context.event.EventListener
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Access to Plane's REST API (`/api/v1/`) with the service token.
 *
 * ⚠️ Bodies go out as self-serialized JSON strings, responses come back as typed classes instead of
 * `JsonNode` (Jackson 3). Why, and why a bug report is created in two steps: `docs/integrations.md`.
 */
@Service
class PlaneApiService(
    private val planeConfig: PlaneConfig,
) : PlaneDeployClient {

    private val logger = LoggerFactory.getLogger(PlaneApiService::class.java)

    companion object {
        /** Plane's `FILE_SIZE_LIMIT`; it rejects anything larger anyway. */
        const val MAX_ATTACHMENT_BYTES = 5L * 1024 * 1024

        val PRIORITIES = listOf("urgent", "high", "medium", "low", "none")

        /** State group "cancelled": the panel never touches such tickets. */
        const val CANCELLED_GROUP = "cancelled"

        /** Rough filter before uploading; whatever Plane still rejects counts as not transferred. */
        fun isUploadableType(mimeType: String): Boolean =
            mimeType.startsWith("image/") || mimeType.startsWith("video/")

        private const val PAGE_SIZE = 100
        private const val MAX_ISSUE_PAGES = 20
        private const val MAX_TITLE_LENGTH = 255
        private const val STATES_CACHE_MILLIS = 10 * 60 * 1000L
        private const val PRIORITY_NONE = "none"
        private const val DEFAULT_LABEL_COLOR = "#5865F2"
    }

    private val restClient = planeRestClient()

    private val jsonMapper = jacksonObjectMapper()

    /** Project identifier → UUID; never changes. */
    private val projectIdCache = ConcurrentHashMap<String, String>()

    /** `projectId/labelName` → label UUID. */
    private val labelIdCache = ConcurrentHashMap<String, String>()

    /** `projectId/stateUuid` → state name. */
    private val stateNameCache = ConcurrentHashMap<String, String>()

    private val memberNameCache = ConcurrentHashMap<String, String>()

    private data class CachedStates(val states: List<StateEntry>, val at: Long)

    private val projectStatesCache = ConcurrentHashMap<String, CachedStates>()

    @Volatile private var selfUserId: String? = null

    private fun headers(): HttpHeaders = HttpHeaders().apply {
        contentType = MediaType.APPLICATION_JSON
        set("X-Api-Key", planeConfig.apiToken)
    }

    private fun base() = "${planeConfig.baseUrl}/api/v1/workspaces/${planeConfig.workspaceSlug}"

    private fun projectUrl(projectId: String) = "${base()}/projects/$projectId"

    private fun issueUrlOf(projectId: String, issueId: String) = "${projectUrl(projectId)}/issues/$issueId"

    private inline fun <reified T : Any> getJson(uri: String): T? =
        restClient.get()
            .uri(uri)
            .headers { it.addAll(headers()) }
            .retrieve()
            .body(T::class.java)

    private fun post(uri: String, payload: Any): RestClient.ResponseSpec =
        restClient.post()
            .uri(uri)
            .headers { it.addAll(headers()) }
            .body(jsonMapper.writeValueAsString(payload))
            .retrieve()

    private fun patch(uri: String, payload: Any) {
        restClient.patch()
            .uri(uri)
            .headers { it.addAll(headers()) }
            .body(jsonMapper.writeValueAsString(payload))
            .retrieve()
            .toBodilessEntity()
    }

    /** Null if the project does not exist, which means the tag mapping is stale. */
    fun resolveProjectId(identifier: String): String? {
        projectIdCache[identifier]?.let { return it }
        fetchProjects() ?: return null
        return projectIdCache[identifier]
    }

    fun listProjects(): List<ProjectEntry> = fetchProjects().orEmpty()

    private fun fetchProjects(): List<ProjectEntry>? =
        getJson<ProjectListResponse>("${base()}/projects/?per_page=$PAGE_SIZE")?.results?.also { projects ->
            projects.forEach { if (it.identifier.isNotBlank() && it.id.isNotBlank()) projectIdCache[it.identifier] = it.id }
        }

    /** Does not create the label; if it is missing, the report goes out without one. */
    fun resolveLabelId(projectId: String, labelName: String): String? {
        val cacheKey = "$projectId/$labelName"
        labelIdCache[cacheKey]?.let { return it }
        val labels = fetchLabels(projectId) ?: return null
        labels.forEach { if (it.id.isNotBlank()) labelIdCache["$projectId/${it.name}"] = it.id }
        return labelIdCache[cacheKey]
    }

    fun listLabels(projectId: String): List<LabelEntry> = fetchLabels(projectId).orEmpty()

    private fun fetchLabels(projectId: String): List<LabelEntry>? =
        getJson<LabelListResponse>("${projectUrl(projectId)}/labels/?per_page=$PAGE_SIZE")?.results

    /** Like [resolveLabelId], but creates a missing label. Null if that fails too. */
    fun ensureLabel(projectId: String, labelName: String, color: String = DEFAULT_LABEL_COLOR): String? {
        resolveLabelId(projectId, labelName)?.let { return it }
        val created = post("${projectUrl(projectId)}/labels/", mapOf("name" to labelName, "color" to color))
            .body(LabelEntry::class.java)
        val id = created?.id?.takeIf { it.isNotBlank() } ?: return null
        labelIdCache["$projectId/$labelName"] = id
        logger.info("Plane label '{}' created in project {}", labelName, projectId)
        return id
    }

    /**
     * [sequenceId] is needed for the link. [existed] = Plane answered 409 (same
     * `external_source`/`external_id` in the project); [id] is then the existing item.
     */
    data class CreatedIssue(val id: String, val sequenceId: Int, val existed: Boolean = false)

    /** Step 1 of a bug report: triage + intake queue, creator is the token owner. */
    fun createIntakeIssue(projectId: String, title: String, descriptionHtml: String): CreatedIssue {
        val payload = mapOf(
            "issue" to mapOf(
                "name" to title.take(MAX_TITLE_LENGTH),
                "description_html" to descriptionHtml,
                "priority" to PRIORITY_NONE,
            )
        )
        val body = post("${projectUrl(projectId)}/intake-issues/", payload)
            .body(IntakeCreateResponse::class.java)
            ?: throw IllegalStateException("Plane returned no answer when creating the intake item")

        val detail = body.issueDetail
        val id = detail?.id?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Plane answer contains no work item ID")
        return CreatedIssue(id, detail.sequenceId)
    }

    /**
     * Regular work item in one call (`created_by` is sent directly), without `state` it lands in the
     * project's default state. An unknown [priority] becomes `none` so a stale modal does not fail with
     * a 400.
     */
    fun createWorkItem(
        projectId: String,
        title: String,
        descriptionHtml: String,
        createdByPlaneUserId: String?,
        priority: String = PRIORITY_NONE,
        externalSource: String? = null,
        externalId: String? = null,
        labelIds: List<String> = emptyList(),
    ): CreatedIssue {
        val payload = buildMap<String, Any> {
            put("name", title.take(MAX_TITLE_LENGTH))
            put("description_html", descriptionHtml)
            put("priority", priority.takeIf { it in PRIORITIES } ?: PRIORITY_NONE)
            if (createdByPlaneUserId != null) put("created_by", createdByPlaneUserId)
            if (externalSource != null && externalId != null) {
                put("external_source", externalSource)
                put("external_id", externalId)
            }
            if (labelIds.isNotEmpty()) put("labels", labelIds)
        }
        val body = try {
            post("${projectUrl(projectId)}/issues/", payload)
                .body(IssueDetail::class.java)
                ?: throw IllegalStateException("Plane returned no answer when creating the work item")
        } catch (e: HttpClientErrorException.Conflict) {
            return existingAfterConflict(projectId, e)
        }

        return CreatedIssue(
            body.id.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Plane answer contains no work item ID"),
            body.sequenceId,
        )
    }

    /**
     * The 409 names the `id` of the existing item. Plane's check is not atomic, so the double-click
     * guard of the handover lives in the panel.
     */
    private fun existingAfterConflict(projectId: String, conflict: HttpClientErrorException.Conflict): CreatedIssue {
        val existingId = runCatching {
            jsonMapper.readValue(conflict.responseBodyAsString, ConflictResponse::class.java).id
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: throw conflict
        val existing = getIssue(projectId, existingId)
        return CreatedIssue(existingId, existing?.sequenceId ?: 0, existed = true)
    }

    /**
     * Step 2 of a bug report: reporter as creator and label in one PATCH. If it fails, the report stays
     * with the bot as creator.
     */
    fun updateAuthorAndLabel(projectId: String, issueId: String, planeUserId: String?, labelId: String?) {
        val payload = buildMap<String, Any> {
            if (planeUserId != null) put("created_by", planeUserId)
            if (labelId != null) put("labels", listOf(labelId))
        }
        patch("${issueUrlOf(projectId, issueId)}/", payload)
    }

    /** On a state change the webhook often delivers only the UUID (`state_id`). */
    fun resolveStateName(projectId: String, stateId: String): String? {
        stateNameCache["$projectId/$stateId"]?.let { return it }
        fetchStates(projectId) ?: return null
        return stateNameCache["$projectId/$stateId"]
    }

    override fun projectStates(projectId: String): List<StateEntry> {
        projectStatesCache[projectId]
            ?.takeIf { System.currentTimeMillis() - it.at < STATES_CACHE_MILLIS }
            ?.let { return it.states }
        val states = fetchStates(projectId) ?: return emptyList()
        projectStatesCache[projectId] = CachedStates(states, System.currentTimeMillis())
        return states
    }

    private fun fetchStates(projectId: String): List<StateEntry>? =
        getJson<StateListResponse>("${projectUrl(projectId)}/states/?per_page=$PAGE_SIZE")?.results?.also { states ->
            states.forEach { if (it.id.isNotBlank()) stateNameCache["$projectId/${it.id}"] = it.name }
        }

    fun resolveStateIdByName(projectId: String, stateName: String): String? =
        projectStates(projectId).firstOrNull { it.name.equals(stateName, ignoreCase = true) }?.id

    /**
     * UUID of the token owner, to recognize our own comments in the webhook. Read from the API instead of
     * a setting so nothing drifts apart when the service account is recreated.
     */
    fun resolveSelfUserId(): String? {
        selfUserId?.let { return it }
        val me = getJson<SelfResponse>("${planeConfig.baseUrl}/api/v1/users/me/") ?: return null
        return me.id.takeIf { it.isNotBlank() }?.also { selfUserId = it }
    }

    fun resolveMemberName(userId: String): String? {
        memberNameCache[userId]?.let { return it }
        val members = getJson<Array<MemberEntry>>("${base()}/members/?per_page=$PAGE_SIZE") ?: return null
        members.forEach { if (it.id.isNotBlank()) memberNameCache[it.id] = it.displayName.ifBlank { it.firstName } }
        return memberNameCache[userId]
    }

    /**
     * Request presign, upload the file, confirm the upload. ⚠️ The confirmation does not check whether the
     * file arrived, so it only runs after a successful upload.
     *
     * @return true if the file is in object storage
     */
    fun uploadAttachment(
        projectId: String,
        issueId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): Boolean {
        val attachmentsUrl = "${issueUrlOf(projectId, issueId)}/issue-attachments"
        val presign = post("$attachmentsUrl/", mapOf("name" to fileName, "type" to mimeType, "size" to bytes.size))
            .body(AttachmentPresignResponse::class.java) ?: return false
        val assetId = presign.assetId?.takeIf { it.isNotBlank() } ?: return false
        val upload = presign.uploadData ?: return false

        uploadToStorage(upload, fileName, mimeType, bytes)
        patch("$attachmentsUrl/$assetId/", emptyMap<String, Any>())
        return true
    }

    private fun uploadToStorage(upload: UploadData, fileName: String, mimeType: String, bytes: ByteArray) {
        val boundary = "----PanelUpload" + UUID.randomUUID().toString().replace("-", "")
        restClient.post()
            .uri(PlaneUpload.url(planeConfig.baseUrl, upload.url))
            .header("Content-Type", PlaneUpload.contentType(boundary))
            .body(PlaneUpload.body(boundary, upload.fields, fileName, mimeType, bytes))
            .retrieve()
            .toBodilessEntity()
    }

    /** The author is technically the service account, so the real writer is named in the text. */
    override fun addComment(projectId: String, issueId: String, commentHtml: String) {
        post("${issueUrlOf(projectId, issueId)}/comments/", mapOf("comment_html" to commentHtml)).toBodilessEntity()
    }

    /** ⚠️ The `browse` route, not `/projects/…/issues/…`: only it also works for the intake queue. */
    fun issueUrl(projectIdentifier: String, sequenceId: Int): String =
        "${planeConfig.browseBase()}$projectIdentifier-$sequenceId/"

    /** Like [issueUrl], but from the identifier (`PROJ-170`). */
    fun issueUrl(issueKey: String): String =
        "${planeConfig.browseBase()}$issueKey/"

    fun listModules(projectId: String): List<ModuleEntry> =
        getJson<ModuleListResponse>("${projectUrl(projectId)}/modules/?per_page=$PAGE_SIZE")?.results.orEmpty()

    fun listModuleIssueIds(projectId: String, moduleId: String): List<String> =
        getJson<ModuleIssueListResponse>(
            "${projectUrl(projectId)}/modules/$moduleId/module-issues/?per_page=$PAGE_SIZE&fields=id"
        )?.results.orEmpty().map { it.id }.filter { it.isNotBlank() }

    /** All work items of a project (without intake), paged via the cursor. */
    fun listIssues(projectId: String): List<IssueSummary> {
        val all = mutableListOf<IssueSummary>()
        var cursor: String? = null
        repeat(MAX_ISSUE_PAGES) {
            val uri = "${projectUrl(projectId)}/issues/?per_page=$PAGE_SIZE&fields=id,name,sequence_id,state,labels" +
                (cursor?.let { "&cursor=$it" } ?: "")
            val page = getJson<IssuePage>(uri) ?: return all
            all += page.results
            if (!page.nextPageResults || page.nextCursor.isNullOrBlank()) return all
            cursor = page.nextCursor
        }
        return all
    }

    /** Null if the identifier does not exist. */
    override fun findIssueByKey(key: String): IssueRef? = try {
        getJson<IssueRef>("${base()}/issues/$key/")?.takeIf { it.id.isNotBlank() }
    } catch (e: HttpClientErrorException.NotFound) {
        null
    }

    override fun getIssue(projectId: String, issueId: String): IssueRef? =
        getJson<IssueRef>("${issueUrlOf(projectId, issueId)}/")

    override fun setIssueState(projectId: String, issueId: String, stateId: String) {
        patch("${issueUrlOf(projectId, issueId)}/", mapOf("state" to stateId))
    }

    /** Another Plane, workspace or token: every cached ID may be wrong now. */
    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key in PlaneSettings.CONNECTION_KEYS) clearCaches()
    }

    fun clearCaches() {
        projectIdCache.clear()
        labelIdCache.clear()
        stateNameCache.clear()
        memberNameCache.clear()
        projectStatesCache.clear()
        selfUserId = null
        logger.info("Plane caches cleared")
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ProjectListResponse(val results: List<ProjectEntry> = emptyList())

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ProjectEntry(val id: String = "", val identifier: String = "", val name: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class LabelListResponse(val results: List<LabelEntry> = emptyList())

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class LabelEntry(val id: String = "", val name: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class IntakeCreateResponse(
        @JsonProperty("issue_detail") val issueDetail: IssueDetail? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class IssueDetail(
        val id: String = "",
        @JsonProperty("sequence_id") val sequenceId: Int = 0,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class SelfResponse(val id: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ConflictResponse(val id: String = "", val error: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class AttachmentPresignResponse(
        @JsonProperty("asset_id") val assetId: String? = null,
        @JsonProperty("upload_data") val uploadData: UploadData? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class UploadData(
        val url: String = "",
        val fields: Map<String, String> = emptyMap(),
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class StateListResponse(val results: List<StateEntry> = emptyList())

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class StateEntry(val id: String = "", val name: String = "", val group: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class IssueSummary(
        val id: String = "",
        val name: String = "",
        @JsonProperty("sequence_id") val sequenceId: Int = 0,
        val state: String = "",
        val labels: List<String> = emptyList(),
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ModuleListResponse(val results: List<ModuleEntry> = emptyList())

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ModuleEntry(val id: String = "", val name: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ModuleIssueListResponse(val results: List<ModuleIssueEntry> = emptyList())

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ModuleIssueEntry(val id: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class IssuePage(
        val results: List<IssueSummary> = emptyList(),
        @JsonProperty("next_cursor") val nextCursor: String? = null,
        @JsonProperty("next_page_results") val nextPageResults: Boolean = false,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class IssueRef(
        val id: String = "",
        val name: String = "",
        @JsonProperty("sequence_id") val sequenceId: Int = 0,
        val state: String = "",
        val project: String = "",
        val labels: List<String> = emptyList(),
    )

    /** The members endpoint returns a bare array, not `{results: […]}`. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class MemberEntry(
        val id: String = "",
        @JsonProperty("display_name") val displayName: String = "",
        @JsonProperty("first_name") val firstName: String = "",
    )
}
