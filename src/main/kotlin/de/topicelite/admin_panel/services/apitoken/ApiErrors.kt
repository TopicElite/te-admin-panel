package de.topicelite.admin_panel.services.apitoken

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletResponse

/**
 * Error responses of the API (`/api/v1/…`): always `{"code": …, "message": …}` plus optional extra fields and
 * `apiRevision` (`ApiChanges`), so an AI tool notices a change even from an error.
 * Domain errors are 4xx, never 5xx: Cloudflare would otherwise replace the body of 5xx responses with its own page.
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

/** Domain error in a `/api/v1` controller; `ApiV1ExceptionHandler` turns it into the JSON response. */
class ApiRequestException(
    val status: Int,
    val code: String,
    override val message: String,
    val extra: Map<String, Any?> = emptyMap(),
) : RuntimeException(message)
