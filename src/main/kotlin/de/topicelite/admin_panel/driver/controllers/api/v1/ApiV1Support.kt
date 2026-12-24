package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiErrors
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthentication
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthenticationFilter
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.core.Authentication
import java.time.LocalDateTime

/**
 * Shared helpers of the `/api/v1` controllers: owner from the token, rights check per action, strict
 * reading of JSON bodies. The chain's scope rule is the first guard; [requireRight] additionally checks
 * the action's **specific** browser right where a scope bundles several rights (e.g. `txadmin-test:read`).
 */
object ApiV1 {

    const val MAX_DEV_NOTE = 2000
    const val MINUTE_SECONDS = 60L
    const val HOUR_SECONDS = 3600L

    fun principal(authentication: Authentication): ApiPrincipal =
        (authentication as? ApiTokenAuthentication)?.principal
            ?: throw ApiRequestException(401, "UNAUTHORIZED", "A valid API token is required.")

    /** [right] = English name as in the browser, for the error message. */
    fun requireRight(principal: ApiPrincipal, right: String, check: (WebUserPermissions) -> Boolean) {
        if (!check(principal.permissions)) {
            throw ApiRequestException(403, "NO_PERMISSION", "You lack the permission “$right” in the panel.")
        }
    }

    /** Writes the error code to the log (`api_token_usage.detail`) and rethrows. */
    inline fun <T> logged(request: HttpServletRequest, block: () -> T): T = try {
        block()
    } catch (e: ApiRequestException) {
        request.setAttribute(ApiTokenAuthenticationFilter.DETAIL_ATTRIBUTE, e.code)
        throw e
    }

    /** 429 with the wait time from the rate limiter. */
    fun rateLimited(retryAfterSeconds: Long, message: String) =
        ApiRequestException(429, "RATE_LIMITED", message, mapOf("retryAfterSeconds" to retryAfterSeconds))

    fun target(request: HttpServletRequest, id: Long?) {
        request.setAttribute(ApiTokenAuthenticationFilter.TARGET_ID_ATTRIBUTE, id)
    }

    fun iso(at: LocalDateTime?): String? = at?.atOffset(SystemTime.UTC)?.toString()

    /** Rejects unknown fields: otherwise a caller might think it can set e.g. `status`. */
    fun rejectUnknown(body: Map<String, Any?>, allowed: Set<String>) {
        val unknown = body.keys - allowed
        if (unknown.isNotEmpty()) {
            throw ApiRequestException(400, "UNKNOWN_FIELD",
                "Unknown fields: ${unknown.sorted().joinToString(", ")}. Allowed: ${allowed.sorted().joinToString(", ")}")
        }
    }

    fun invalid(field: String, hint: String) =
        ApiRequestException(400, "INVALID_FIELD", "Field “$field”: $hint.", mapOf("field" to field))

    /** Trimmed text; empty counts as missing. */
    fun text(body: Map<String, Any?>, field: String, required: Boolean): String? {
        val raw = body[field]
        if (raw == null) {
            if (required) throw invalid(field, "required")
            return null
        }
        val value = (raw as? String ?: throw invalid(field, "must be a text")).trim()
        if (value.isEmpty()) {
            if (required) throw invalid(field, "must not be empty")
            return null
        }
        return value
    }

    fun bool(body: Map<String, Any?>, field: String): Boolean? = when (val raw = body[field]) {
        null -> null
        is Boolean -> raw
        else -> throw invalid(field, "must be true or false")
    }

    inline fun <reified E : Enum<E>> enumValue(body: Map<String, Any?>, field: String, required: Boolean): E? {
        val raw = body[field]
        val allowed = enumValues<E>()
        if (raw == null) {
            if (required) throw invalid(field, "required, allowed: ${allowed.joinToString(", ") { it.name }}")
            return null
        }
        val text = raw as? String ?: throw invalid(field, "must be a text")
        return allowed.firstOrNull { it.name.equals(text.trim(), ignoreCase = true) }
            ?: throw invalid(field, "allowed: ${allowed.joinToString(", ") { it.name }}")
    }

    /**
     * Changelog text (one point per line, `ChangelogLines`): text with line breaks or a list of points.
     * Returns the cleaned text. [previous] = current text; if unchanged, the line limits do not apply
     * (older texts may hold up to 500 characters in one line).
     */
    fun changelogText(body: Map<String, Any?>, field: String, required: Boolean, previous: String? = null): String? {
        val raw = body[field]
        val joined = when (raw) {
            null -> if (required) throw invalid(field, "required") else return null
            is String -> raw
            is List<*> -> raw.joinToString("\n") { it as? String ?: throw invalid(field, "must be a text or a list of texts") }
            else -> throw invalid(field, "must be a text or a list of texts")
        }
        ChangelogLines.problemMessage(joined, previous)?.let {
            throw ApiRequestException(
                400, "INVALID_FIELD", "Field “$field”: ${ApiErrors.text(it)}",
                mapOf(
                    "field" to field,
                    "limits" to mapOf("maxPoints" to ChangelogLines.MAX_POINTS, "maxPointLength" to ChangelogLines.MAX_POINT_LENGTH),
                    "pointLengths" to ChangelogLines.points(joined).map { p -> p.length },
                    "hint" to "One point per line: at most ${ChangelogLines.MAX_POINTS} points of ${ChangelogLines.MAX_POINT_LENGTH} characters each. " +
                        "Split long texts into several short points, either with line breaks " +
                        "(\"$field\": \"First point\\nSecond point\") or as a list (\"$field\": [\"First point\", \"Second point\"]). " +
                        "Every point becomes its own line in the changelog. What is new: GET /api/v1/changes?since=1",
                ),
            )
        }
        return ChangelogLines.clean(joined)
    }

    /** List or text with [separators] → trimmed, non-empty entries. */
    fun list(body: Map<String, Any?>, field: String, hint: String, vararg separators: Char): List<String>? = when (val raw = body[field]) {
        null -> null
        is List<*> -> raw.map { it as? String ?: throw invalid(field, hint) }
        is String -> raw.split(*separators)
        else -> throw invalid(field, hint)
    }?.map { it.trim() }?.filter { it.isNotEmpty() }

    /** Plane identifiers as list or text; `null` when the field is missing. Invalid identifiers are an error, not silently dropped. */
    fun planeTickets(body: Map<String, Any?>, field: String = "planeTickets"): Set<String>? =
        list(body, field, "must be a list of identifiers like SCRIPTING-121", ',', ' ', '\n', ';')?.let { raw ->
            val parsed = PlaneDeploySyncService.parseKeys(raw.joinToString(","))
            val rejected = raw.map { it.uppercase() }.filter { it !in parsed }
            if (rejected.isNotEmpty()) throw invalid(field, "invalid or too many: ${rejected.joinToString(", ")}")
            parsed
        }

    /** [value] unchanged if it has at most [max] characters. */
    fun limited(field: String, value: String?, max: Int): String? = value?.also {
        if (it.length > max) throw invalid(field, "at most $max characters")
    }

    /** Note on the deploy request, at most [MAX_DEV_NOTE] characters. */
    fun checkDevNote(devNote: String?): String? = limited("devNote", devNote, MAX_DEV_NOTE)

    fun visibility(changelogInternal: Boolean): ChangelogVisibility =
        if (changelogInternal) ChangelogVisibility.INTERNAL else ChangelogVisibility.PUBLIC

    /** The token owner's panel account, freshly loaded. */
    fun owner(webUserRepository: WebUserRepository, principal: ApiPrincipal): WebUser =
        webUserRepository.findById(principal.webUserId).orElseThrow {
            ApiRequestException(403, "USER_INACTIVE", "Panel account not found.")
        }

    /** Link to the deploy page when the panel's address is known. */
    fun deployPageUrl(mainConfig: MainConfig): String? = mainConfig.domain.takeIf { it.isNotBlank() }?.let { "$it/deploy" }
}
