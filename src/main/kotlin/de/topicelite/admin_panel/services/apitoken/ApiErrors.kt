package de.topicelite.admin_panel.services.apitoken

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletResponse

/**
 * Fehlerantworten der API (`/api/v1/…`) — immer `{"code": …, "message": …}` plus optionale Zusatzfelder und
 * `apiRevision` (Stand der API, `ApiChanges`), damit ein KI-Werkzeug auch am Fehler merkt, dass sich etwas geändert hat.
 * Fachliche Fehler sind 4xx, nie 5xx: Cloudflare ersetzt den Rumpf von 5xx-Antworten sonst durch eine eigene Seite.
 */
object ApiErrors {
    private val mapper = ObjectMapper()

    fun body(code: String, message: String, extra: Map<String, Any?> = emptyMap()): Map<String, Any?> =
        linkedMapOf<String, Any?>("code" to code, "message" to message).apply {
            putAll(extra)
            put("apiRevision", ApiChanges.REVISION)
        }

    fun write(response: HttpServletResponse, status: Int, code: String, message: String) {
        if (response.isCommitted) return
        response.status = status
        response.contentType = "application/json"
        response.characterEncoding = "UTF-8"
        response.writer.write(mapper.writeValueAsString(body(code, message)))
    }
}

/** Fachlicher Fehler in einem `/api/v1`-Controller → `ApiV1ExceptionHandler` macht daraus die JSON-Antwort. */
class ApiRequestException(
    val status: Int,
    val code: String,
    override val message: String,
    val extra: Map<String, Any?> = emptyMap(),
) : RuntimeException(message)
