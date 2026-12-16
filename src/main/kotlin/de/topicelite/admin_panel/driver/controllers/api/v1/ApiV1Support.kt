package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthentication
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthenticationFilter
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.core.Authentication
import java.time.LocalDateTime

/**
 * Gemeinsame Hilfen der `/api/v1`-Controller: Besitzer aus dem Token, Rechte-Prüfung je Aktion, strenges
 * Lesen von JSON-Rümpfen. Die Scope-Regel der Kette ist die erste Sicherung; [requireRight] prüft zusätzlich
 * das **konkrete** Browser-Recht der Aktion, wo ein Scope mehrere Rechte bündelt (z. B. `txadmin-test:read`).
 */
object ApiV1 {

    const val MAX_DEV_NOTE = 2000
    const val MINUTE_SECONDS = 60L
    const val HOUR_SECONDS = 3600L

    fun principal(authentication: Authentication): ApiPrincipal =
        (authentication as? ApiTokenAuthentication)?.principal
            ?: throw ApiRequestException(401, "UNAUTHORIZED", "Gültiger API-Token erforderlich.")

    /** [right] = Name wie im Browser, für die Fehlermeldung. */
    fun requireRight(principal: ApiPrincipal, right: String, check: (WebUserPermissions) -> Boolean) {
        if (!check(principal.permissions)) {
            throw ApiRequestException(403, "NO_PERMISSION", "Dir fehlt im Panel das Recht „$right“.")
        }
    }

    /** Fehler-Code ins Protokoll (`api_token_usage.detail`) und weiterwerfen. */
    inline fun <T> logged(request: HttpServletRequest, block: () -> T): T = try {
        block()
    } catch (e: ApiRequestException) {
        request.setAttribute(ApiTokenAuthenticationFilter.DETAIL_ATTRIBUTE, e.code)
        throw e
    }

    /** 429 mit der Wartezeit aus dem Rate-Limiter. */
    fun rateLimited(retryAfterSeconds: Long, message: String) =
        ApiRequestException(429, "RATE_LIMITED", message, mapOf("retryAfterSeconds" to retryAfterSeconds))

    fun target(request: HttpServletRequest, id: Long?) {
        request.setAttribute(ApiTokenAuthenticationFilter.TARGET_ID_ATTRIBUTE, id)
    }

    fun iso(at: LocalDateTime?): String? = at?.atOffset(SystemTime.UTC)?.toString()

    /** Unbekannte Felder abweisen: sonst glaubt jemand, er könne z. B. `status` setzen. */
    fun rejectUnknown(body: Map<String, Any?>, allowed: Set<String>) {
        val unknown = body.keys - allowed
        if (unknown.isNotEmpty()) {
            throw ApiRequestException(400, "UNKNOWN_FIELD",
                "Unbekannte Felder: ${unknown.sorted().joinToString(", ")}. Erlaubt: ${allowed.sorted().joinToString(", ")}")
        }
    }

    fun invalid(field: String, hint: String) =
        ApiRequestException(400, "INVALID_FIELD", "Feld „$field“: $hint.", mapOf("field" to field))

    /** Getrimmter Text; leer zählt als fehlend. */
    fun text(body: Map<String, Any?>, field: String, required: Boolean): String? {
        val raw = body[field]
        if (raw == null) {
            if (required) throw invalid(field, "Pflichtfeld")
            return null
        }
        val value = (raw as? String ?: throw invalid(field, "Text")).trim()
        if (value.isEmpty()) {
            if (required) throw invalid(field, "darf nicht leer sein")
            return null
        }
        return value
    }

    fun bool(body: Map<String, Any?>, field: String): Boolean? = when (val raw = body[field]) {
        null -> null
        is Boolean -> raw
        else -> throw invalid(field, "true oder false")
    }

    inline fun <reified E : Enum<E>> enumValue(body: Map<String, Any?>, field: String, required: Boolean): E? {
        val raw = body[field]
        val allowed = enumValues<E>()
        if (raw == null) {
            if (required) throw invalid(field, "Pflichtfeld, erlaubt: ${allowed.joinToString(", ") { it.name }}")
            return null
        }
        val text = raw as? String ?: throw invalid(field, "Text")
        return allowed.firstOrNull { it.name.equals(text.trim(), ignoreCase = true) }
            ?: throw invalid(field, "erlaubt: ${allowed.joinToString(", ") { it.name }}")
    }

    /**
     * Changelog-Text (ein Punkt je Zeile, `ChangelogLines`): Text mit Zeilenumbrüchen oder Liste von Punkten.
     * Gibt den bereinigten Text zurück. [previous] = bisheriger Text; bleibt er gleich, gelten die neuen
     * Grenzen nicht (Alttexte bis 500 Zeichen in einer Zeile).
     */
    fun changelogText(body: Map<String, Any?>, field: String, required: Boolean, previous: String? = null): String? {
        val raw = body[field]
        val joined = when (raw) {
            null -> if (required) throw invalid(field, "Pflichtfeld") else return null
            is String -> raw
            is List<*> -> raw.joinToString("\n") { it as? String ?: throw invalid(field, "Text oder Liste von Texten") }
            else -> throw invalid(field, "Text oder Liste von Texten")
        }
        ChangelogLines.problem(joined, previous)?.let {
            throw ApiRequestException(
                400, "INVALID_FIELD", "Feld „$field“: $it",
                mapOf(
                    "field" to field,
                    "limits" to mapOf("maxPoints" to ChangelogLines.MAX_POINTS, "maxPointLength" to ChangelogLines.MAX_POINT_LENGTH),
                    "pointLengths" to ChangelogLines.points(joined).map { p -> p.length },
                    "hint" to "Ein Punkt je Zeile: höchstens ${ChangelogLines.MAX_POINTS} Punkte mit je ${ChangelogLines.MAX_POINT_LENGTH} Zeichen. " +
                        "Teile lange Texte in mehrere kurze Punkte, entweder mit Zeilenumbrüchen " +
                        "(\"$field\": \"Erster Punkt\\nZweiter Punkt\") oder als Liste (\"$field\": [\"Erster Punkt\", \"Zweiter Punkt\"]). " +
                        "Jeder Punkt erscheint im Changelog als eigene Zeile. Neuerungen: GET /api/v1/changes?since=1",
                ),
            )
        }
        return ChangelogLines.clean(joined)
    }

    /** Liste oder Text mit Trennzeichen [separators] → getrimmte, nicht leere Einträge. */
    fun list(body: Map<String, Any?>, field: String, hint: String, vararg separators: Char): List<String>? = when (val raw = body[field]) {
        null -> null
        is List<*> -> raw.map { it as? String ?: throw invalid(field, hint) }
        is String -> raw.split(*separators)
        else -> throw invalid(field, hint)
    }?.map { it.trim() }?.filter { it.isNotEmpty() }

    /** Plane-Kürzel als Liste oder Text; `null`, wenn das Feld fehlt. Ungültige Kürzel sind ein Fehler, kein Verlust. */
    fun planeTickets(body: Map<String, Any?>, field: String = "planeTickets"): Set<String>? =
        list(body, field, "Liste von Kürzeln wie SCRIPTING-121", ',', ' ', '\n', ';')?.let { raw ->
            val parsed = PlaneDeploySyncService.parseKeys(raw.joinToString(","))
            val rejected = raw.map { it.uppercase() }.filter { it !in parsed }
            if (rejected.isNotEmpty()) throw invalid(field, "ungültig oder zu viele: ${rejected.joinToString(", ")}")
            parsed
        }

    /** [value] unverändert, wenn es höchstens [max] Zeichen hat. */
    fun limited(field: String, value: String?, max: Int): String? = value?.also {
        if (it.length > max) throw invalid(field, "höchstens $max Zeichen")
    }

    /** Notiz zur Deploy-Anfrage, höchstens [MAX_DEV_NOTE] Zeichen. */
    fun checkDevNote(devNote: String?): String? = limited("devNote", devNote, MAX_DEV_NOTE)

    fun visibility(changelogInternal: Boolean): ChangelogVisibility =
        if (changelogInternal) ChangelogVisibility.INTERNAL else ChangelogVisibility.PUBLIC

    /** Das Panel-Konto des Token-Besitzers, frisch geladen. */
    fun owner(webUserRepository: WebUserRepository, principal: ApiPrincipal): WebUser =
        webUserRepository.findById(principal.webUserId).orElseThrow {
            ApiRequestException(403, "USER_INACTIVE", "Panel-Konto nicht gefunden.")
        }

    /** Link auf die Deploy-Seite, wenn die Adresse des Panels bekannt ist. */
    fun deployPageUrl(mainConfig: MainConfig): String? = mainConfig.domain.takeIf { it.isNotBlank() }?.let { "$it/deploy" }
}
