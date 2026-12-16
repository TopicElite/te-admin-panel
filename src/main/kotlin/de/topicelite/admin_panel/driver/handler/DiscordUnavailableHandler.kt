package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.discord.gateway.DiscordUnavailableException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.servlet.ModelAndView

/**
 * A page or endpoint that needs Discord while the bot is not connected: HTML requests get the page
 * "Bot nicht eingerichtet → Einstellungen" (`discord-unavailable.html`), API calls `503` as JSON.
 * Thrown by `DiscordGateway.requireGuild()`.
 */
@ControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class DiscordUnavailableHandler {

    @ExceptionHandler(DiscordUnavailableException::class)
    fun handle(e: DiscordUnavailableException, request: HttpServletRequest, response: HttpServletResponse): ModelAndView? {
        response.status = HttpStatus.SERVICE_UNAVAILABLE.value()
        val wantsJson = request.requestURI.startsWith("/api/") ||
            request.getHeader("Accept")?.contains(MediaType.APPLICATION_JSON_VALUE) == true
        if (wantsJson) {
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.characterEncoding = "UTF-8"
            response.writer.write("""{"code":"DISCORD_UNAVAILABLE","error":"${e.message}","message":"${e.message}"}""")
            return null // null = response already written
        }
        return ModelAndView("discord-unavailable")
            .addObject("status", e.status)
    }
}
