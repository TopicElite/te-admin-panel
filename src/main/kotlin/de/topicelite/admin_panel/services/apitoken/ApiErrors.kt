package de.topicelite.admin_panel.services.apitoken

import com.fasterxml.jackson.databind.ObjectMapper
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import jakarta.servlet.http.HttpServletResponse

/**
 * Error responses of the API (`/api/v1/…`): always `{"code": …, "message": …}` plus optional extra fields and
 * `apiRevision` (`ApiChanges`), so an AI tool notices a change even from an error.
 * Every text is English, whatever language the token owner or the panel uses: programs and AI tools read them. Services
 * answer with a [UiMessage], [text] turns it into English.
 * Domain errors are 4xx, never 5xx: Cloudflare would otherwise replace the body of 5xx responses with its own page.
 */
object ApiErrors {
    private val mapper = ObjectMapper()

    /** Own instance instead of the bean: the security chain and the helper objects need it without Spring. */
    private val messages by lazy { PanelMessages(PanelMessageSource()) }

    fun text(message: UiMessage): String = messages.get(message, PanelLanguage.ENGLISH.locale)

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

/** Domain error in a `/api/v1` controller, [message] in English; `ApiV1ExceptionHandler` turns it into the JSON response. */
class ApiRequestException(
    val status: Int,
    val code: String,
    override val message: String,
    val extra: Map<String, Any?> = emptyMap(),
) : RuntimeException(message)
