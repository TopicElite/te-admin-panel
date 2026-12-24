package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.utils.ChangelogLines

/** Body and answer of the `deploy-requests` routes in [ApiV1Controller]. */
object ApiV1DeployRequestJson {

    const val MAX_PATHS = 30
    val API_TRANSFER_MODES = setOf(DeployTransferMode.COPY, DeployTransferMode.DELETE_AND_REUPLOAD)
    val CREATE_FIELDS = setOf(
        "filePaths", "changelogMessage", "devNote", "category", "changeType",
        "transferMode", "planeTickets", "changelogInternal", "sourceServer", "targetServer",
    )

    data class CreateInput(
        val filePaths: String,
        val changelogMessage: String,
        val devNote: String?,
        val category: DeployCategory,
        val changeType: DeployChangeType,
        val transferMode: DeployTransferMode,
        val planeTickets: Set<String>,
        val changelogInternal: Boolean,
        val sourceServer: String? = null,
        val targetServer: String? = null,
    )

    data class EditInput(
        val filePaths: String,
        val pathsChanged: Boolean,
        val changelogMessage: String,
        val devNote: String?,
        val category: DeployCategory,
        val changeType: DeployChangeType,
        val transferMode: DeployTransferMode,
        val planeTickets: Set<String>,
        val changelogInternal: Boolean,
        val sourceServer: String? = null,
        val targetServer: String? = null,
    )

    /** Strict: unknown fields are rejected, so nobody believes they could set e.g. `status`. */
    fun parseCreate(body: Map<String, Any?>): CreateInput {
        ApiV1.rejectUnknown(body, CREATE_FIELDS)
        val paths = checkedPaths(filePaths(body) ?: throw ApiV1.invalid("filePaths", "required"))
        val changelog = ApiV1.changelogText(body, "changelogMessage", required = true)!!
        val devNote = ApiV1.checkDevNote(ApiV1.text(body, "devNote", required = false))
        val category = ApiV1.enumValue<DeployCategory>(body, "category", required = true)!!
        val changeType = ApiV1.enumValue<DeployChangeType>(body, "changeType", required = true)!!
        val transferMode = ApiV1.enumValue<DeployTransferMode>(body, "transferMode", required = false) ?: DeployTransferMode.COPY
        requireApiTransferMode(transferMode)
        val tickets = ApiV1.planeTickets(body) ?: emptySet()
        val internal = ApiV1.bool(body, "changelogInternal") ?: false

        return CreateInput(
            paths.joinToString("\n"), changelog, devNote, category, changeType, transferMode, tickets, internal,
            ApiV1.text(body, "sourceServer", required = false), ApiV1.text(body, "targetServer", required = false),
        )
    }

    /** Like [parseCreate], but everything is optional: missing fields keep the value of [existing]. */
    fun parseEdit(body: Map<String, Any?>, existing: DeployRequest): EditInput {
        ApiV1.rejectUnknown(body, CREATE_FIELDS)
        if (body.isEmpty()) throw ApiRequestException(400, "EMPTY_BODY", "Nothing to change. Allowed: ${CREATE_FIELDS.sorted().joinToString(", ")}")

        val currentPaths = pathsOf(existing.filePaths)
        val paths = filePaths(body)?.let(::checkedPaths) ?: currentPaths
        val changelog = if (body.containsKey("changelogMessage")) {
            ApiV1.changelogText(body, "changelogMessage", required = true, previous = existing.changelogMessage)!!
        } else existing.changelogMessage
        // Sent and empty or null deletes the note.
        val devNote = if (body.containsKey("devNote")) ApiV1.checkDevNote(ApiV1.text(body, "devNote", required = false)) else existing.devNote
        val category = ApiV1.enumValue<DeployCategory>(body, "category", required = false) ?: existing.category
        val changeType = ApiV1.enumValue<DeployChangeType>(body, "changeType", required = false) ?: existing.changeType
        val transferMode = editedTransferMode(body, existing)
        val tickets = ApiV1.planeTickets(body) ?: existing.planeTickets.toSet()
        val internal = ApiV1.bool(body, "changelogInternal") ?: (existing.changelogVisibility == ChangelogVisibility.INTERNAL)

        return EditInput(
            paths.joinToString("\n"), paths != currentPaths, changelog, devNote, category, changeType,
            transferMode, tickets, internal, ApiV1.text(body, "sourceServer", required = false), ApiV1.text(body, "targetServer", required = false),
        )
    }

    private fun editedTransferMode(body: Map<String, Any?>, existing: DeployRequest): DeployTransferMode {
        val requested = ApiV1.enumValue<DeployTransferMode>(body, "transferMode", required = false) ?: return existing.transferMode
        requireApiTransferMode(requested)
        if (existing.transferMode == DeployTransferMode.DELETE_ONLY) {
            throw ApiRequestException(409, "DELETE_ONLY_IN_BROWSER", "Change the mode of a deletion request in the panel.")
        }
        return requested
    }

    private fun requireApiTransferMode(mode: DeployTransferMode) {
        if (mode !in API_TRANSFER_MODES) {
            throw ApiRequestException(400, "TRANSFER_MODE_NOT_ALLOWED",
                "Only ${API_TRANSFER_MODES.joinToString(" or ") { it.name }} over the API. Create deletions on the live server in the panel.")
        }
    }

    private fun filePaths(body: Map<String, Any?>): List<String>? = ApiV1.list(body, "filePaths", "must be a list of texts", '\n')

    private fun checkedPaths(paths: List<String>): List<String> {
        if (paths.isEmpty()) throw ApiV1.invalid("filePaths", "at least one path")
        if (paths.size > MAX_PATHS) throw ApiV1.invalid("filePaths", "at most $MAX_PATHS paths")
        if (paths.size != paths.distinct().size) throw ApiV1.invalid("filePaths", "contains a path twice")
        return paths
    }

    private fun pathsOf(filePaths: String): List<String> = filePaths.split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    /** Without the transfer and rollback log: it holds live paths and SSH output. */
    fun dto(request: DeployRequest): Map<String, Any?> = linkedMapOf(
        "id" to request.id,
        "status" to request.status.name,
        "category" to request.category.name,
        "changeType" to request.changeType.name,
        "transferMode" to (request.transferMode as DeployTransferMode?)?.name,
        "filePaths" to pathsOf(request.filePaths),
        "changelogMessage" to request.changelogMessage,
        "changelogPoints" to ChangelogLines.points(request.changelogMessage),
        "changelogInternal" to (request.changelogVisibility == ChangelogVisibility.INTERNAL),
        "devNote" to request.devNote,
        "planeTickets" to request.planeTickets.sorted(),
        "createdAt" to ApiV1.iso(request.createdAt),
        "deployedAt" to ApiV1.iso(request.deployedAt),
        "rolledBackAt" to ApiV1.iso(request.rolledBackAt),
        "liveAt" to ApiV1.iso(request.liveAt),
        "viaApiToken" to (request.createdViaTokenId != null),
        "sourceServer" to request.sourceServerName,
        "targetServer" to request.targetServerName,
    )
}
