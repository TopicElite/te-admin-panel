package de.topicelite.admin_panel.driver.handler

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.security.SecurityHeadersFilter
import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.RequestDispatcher
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.boot.webmvc.error.ErrorAttributes
import org.springframework.boot.webmvc.error.ErrorController
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.servlet.View
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import java.security.SecureRandom
import java.time.Instant
import java.util.Locale

/**
 * Answers every error dispatch (`/error`) instead of Spring's `BasicErrorController`, so a browser never sees a
 * white page:
 *
 * - **Browser** (`Accept: text/html`, not under `/api/`): the panel page `error.html` with the panel layout, in the
 *   request's language, CSP with nonce, never a message or stack trace. Should that page fail itself (database gone,
 *   broken bean), a static page in both languages takes its place ([FALLBACK_PAGE]).
 * - **Everything else**, and always under `/api/`: JSON in Spring's shape (`timestamp`, `status`, `error`, `path`).
 *
 * Every error except 404 gets an error ID: it is on the page and in the log line, so an administrator finds the
 * stack trace a user reports. 5xx are logged with the exception, other 4xx as one line, 404 only at debug level.
 */
@Controller
class PanelErrorController(
    private val errorAttributes: ErrorAttributes,
    private val views: ThymeleafViewResolver,
) : ErrorController {
    private val log = LoggerFactory.getLogger(PanelErrorController::class.java)
    private val json = jacksonObjectMapper()

    @RequestMapping(PATH)
    fun error(request: HttpServletRequest, response: HttpServletResponse, locale: Locale): ModelAndView? {
        val status = statusOf(request)
        val path = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI) as? String ?: request.requestURI
        val errorId = if (status == HttpStatus.NOT_FOUND.value()) null else newErrorId()
        logError(request, status, path, errorId)
        if (response.isCommitted) return null
        response.status = status
        if (!wantsHtml(request, path)) {
            writeJson(response, status, path)
            return null
        }
        ensureCsp(request, response)
        val model = mapOf("status" to status, "errorId" to errorId, "retryAfter" to retryAfterSeconds(response))
        return ModelAndView(SafeErrorView(views, locale, status, errorId), model)
    }

    /**
     * The status of the failed request. Without one, `/error` was called directly and not dispatched by the
     * container: there is no error to show, so it is an address like any unknown one (404), not a 500.
     */
    private fun statusOf(request: HttpServletRequest): Int {
        val status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) ?: return HttpStatus.NOT_FOUND.value()
        return (status as? Int)?.takeIf { it in 400..599 } ?: HttpStatus.INTERNAL_SERVER_ERROR.value()
    }

    /**
     * Logs the error with the client's address ([ClientAddress], so behind a trusted proxy the real one): who hits a
     * rate limit, or whether someone forges an address, must be visible in the standard log.
     */
    private fun logError(request: HttpServletRequest, status: Int, path: String, errorId: String?) {
        val failure = runCatching { errorAttributes.getError(ServletWebRequest(request)) }.getOrNull()
        val method = OriginalMethodFilter.of(request)
        val client = runCatching { ClientAddress.of(request) }.getOrDefault("unknown")
        when {
            status >= 500 -> log.error("Error {}: {} {} from {} answered {}", errorId, method, path, client, status, failure)
            errorId != null -> log.warn(
                "Error {}: {} {} from {} answered {}{}", errorId, method, path, client, status,
                failure?.let { " (${it.javaClass.simpleName}: ${it.message})" } ?: "",
            )
            else -> log.debug("{} {} answered {}", method, path, status)
        }
    }

    private fun writeJson(response: HttpServletResponse, status: Int, path: String) {
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.characterEncoding = "UTF-8"
        val body = linkedMapOf(
            "timestamp" to Instant.now().toString(),
            "status" to status,
            "error" to (HttpStatus.resolve(status)?.reasonPhrase ?: "Error"),
            "path" to path,
        )
        response.writer.write(json.writeValueAsString(body))
    }

    /**
     * The nonce of the failed request, or a new one when the error happened before the header filter ran (for
     * instance in a filter in front of Spring Security); the header always matches the nonce the page uses.
     */
    private fun ensureCsp(request: HttpServletRequest, response: HttpServletResponse) {
        val nonce = request.getAttribute(SecurityHeadersFilter.NONCE_ATTRIBUTE) as? String
            ?: SecurityHeadersFilter.newNonce().also { request.setAttribute(SecurityHeadersFilter.NONCE_ATTRIBUTE, it) }
        response.setHeader("Content-Security-Policy", SecurityHeadersFilter.policy(nonce))
        response.setHeader("Permissions-Policy", SecurityHeadersFilter.PERMISSIONS_POLICY)
    }

    /** Renders `error.html`; if that fails, the static [FALLBACK_PAGE] — never an empty or half page. */
    internal class SafeErrorView(
        private val views: ThymeleafViewResolver,
        private val locale: Locale,
        private val status: Int,
        private val errorId: String?,
    ) : View {
        private val log = LoggerFactory.getLogger(PanelErrorController::class.java)

        override fun getContentType(): String = HTML_UTF8

        override fun render(model: MutableMap<String, *>?, request: HttpServletRequest, response: HttpServletResponse) {
            try {
                val view = views.resolveViewName(TEMPLATE, locale) ?: error("template '$TEMPLATE' not found")
                view.render(model, request, response)
            } catch (e: Exception) {
                log.error("Error page for error {} could not be rendered, showing the fallback page", errorId, e)
                if (response.isCommitted) return
                response.resetBuffer()
                response.contentType = HTML_UTF8
                response.writer.write(fallbackPage(status, errorId))
            }
        }
    }

    companion object {
        const val PATH = "/error"
        private const val TEMPLATE = "error"
        private const val HTML_UTF8 = "text/html;charset=UTF-8"
        private const val ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val ID_LENGTH = 8
        private val random = SecureRandom()

        /** Seconds from the `Retry-After` header a rate limit set (429), so the page can say how long to wait. */
        fun retryAfterSeconds(response: HttpServletResponse): Long? =
            response.getHeader("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it >= 0 }

        /** Short, unambiguous ID that a user can read out or copy (no 0/O, 1/I). */
        fun newErrorId(): String = buildString { repeat(ID_LENGTH) { append(ID_CHARS[random.nextInt(ID_CHARS.length)]) } }

        /** Pages for people: never under `/api/`, and only when the client asks for HTML (browsers do). */
        fun wantsHtml(request: HttpServletRequest, path: String): Boolean =
            !path.startsWith("/api/") && request.getHeader("Accept")?.contains(MediaType.TEXT_HTML_VALUE) == true

        /** Last resort: no template, no bean, no script; both languages, because the language is unknown here. */
        fun fallbackPage(status: Int, errorId: String?): String = FALLBACK_PAGE
            .replace("{status}", status.toString())
            .replace("{id}", errorId?.let { "<p>Error ID / Fehler-ID: <code>$it</code></p>" } ?: "")

        private val FALLBACK_PAGE = """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
            <meta name="robots" content="noindex"><title>Error {status}</title>
            <style>body{font-family:system-ui,sans-serif;background:#111;color:#eee;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0}main{max-width:480px;padding:32px;border:1px solid #333;border-radius:8px;text-align:center}a{color:#7ab7ff}</style>
            </head>
            <body><main data-panel-error data-status="{status}">
            <h1>Something went wrong</h1><p lang="de">Es ist ein Fehler aufgetreten.</p>
            <p>Error {status} / Fehler {status}</p>{id}
            <p><a href="/">To the start page / Zur Startseite</a></p>
            </main></body></html>
        """.trimIndent()
    }
}
