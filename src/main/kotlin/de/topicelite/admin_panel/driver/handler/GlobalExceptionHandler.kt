package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.exceptions.SanctionRateLimitExceededException
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.http.HttpEntity
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.method.HandlerMethod
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.servlet.ModelAndView
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.net.URI

@ControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(SanctionRateLimitExceededException::class)
    fun handleSanctionRateLimit(request: HttpServletRequest): String {
        val refererPath = runCatching {
            URI(request.getHeader("Referer") ?: return@runCatching null).path.takeIf { it.isNotBlank() }
        }.getOrNull()
        return if (!refererPath.isNullOrBlank()) "redirect:$refererPath?rateLimitExceeded"
        else "redirect:/dashboard?rateLimitExceeded"
    }

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleMaxUploadSize(
        request: HttpServletRequest,
        redirectAttributes: RedirectAttributes,
    ): String {
        redirectAttributes.addFlashAttribute("error", "Datei zu gross (max. 10 MB). Bitte das Bild verkleinern.")
        val referer = runCatching {
            val uri = URI(request.getHeader("Referer") ?: return@runCatching null)
            listOfNotNull(uri.path.takeIf { it.isNotBlank() }, uri.query).joinToString("?")
        }.getOrNull()
        return if (!referer.isNullOrBlank()) "redirect:$referer" else "redirect:/dashboard"
    }

    /**
     * An upload route reached without a multipart body (a hand-made request; a browser form always sends one, an
     * empty file included): the client's mistake, so 400 through the error page ("incomplete request") instead of
     * a 500. The exception stays in the log line. Too large uploads keep their own handler above (more specific).
     */
    @ExceptionHandler(MultipartException::class)
    fun handleBrokenMultipart(response: HttpServletResponse): ModelAndView {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, NO_FILE_SENT)
        return ModelAndView()
    }

    /**
     * A player (account) that does not exist, wherever a route looks it up: pages go to the player list with
     * its banner, everything that answers with data (`@ResponseBody`, `ResponseEntity`, e.g. the ticket
     * transcript) and `/api/` get a plain 404 through the error page. Routes that catch it themselves keep
     * their own answer.
     */
    @ExceptionHandler(UserNotFoundException::class)
    fun handleUserNotFound(request: HttpServletRequest, response: HttpServletResponse, handler: HandlerMethod?): ModelAndView {
        if (answersWithData(request, handler)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND)
            return ModelAndView()
        }
        return ModelAndView(USER_NOT_FOUND_REDIRECT)
    }

    companion object {
        const val USER_NOT_FOUND_REDIRECT = "redirect:/users?errorUserNotFound"
        const val NO_FILE_SENT = "No file was sent: the request is not multipart/form-data."

        fun answersWithData(request: HttpServletRequest, handler: HandlerMethod?): Boolean {
            if (request.requestURI.removePrefix(request.contextPath).startsWith("/api/")) return true
            if (handler == null) return false
            return handler.hasMethodAnnotation(ResponseBody::class.java) ||
                AnnotatedElementUtils.hasAnnotation(handler.beanType, ResponseBody::class.java) ||
                HttpEntity::class.java.isAssignableFrom(handler.method.returnType)
        }
    }
}
