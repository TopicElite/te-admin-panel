package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.login.SessionKillService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor

/**
 * Checks access on every request, so a revoked right applies at once: without team role and admin
 * right — including an owner removed from `panel.owners` — or blocked, all sessions of the user end
 * ([SessionKillService]). Owners cannot be blocked (`docs/owner-and-permissions.md`).
 */
@Component
class WebUserAuthorizationInterceptor(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val sessionKillService: SessionKillService,
) : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val authentication = SecurityContextHolder.getContext().authentication

        if (authentication is OAuth2AuthenticationToken) {
            try {
                val webUser = discordOAuth2Service.getWebUser(authentication)
                val noAccess = (!webUser.webUserActive && !webUser.administrator) || (webUser.blocked && !webUser.panelOwner)
                if (noAccess) {
                    DiscordId.orNull(webUser.user.discordIdLong)?.let { sessionKillService.killSessions(it) }
                    logoutAndRedirect(request, response)
                    return false
                }
            } catch (e: Exception) {
                logoutAndRedirect(request, response)
                return false
            }
        }

        return true
    }

    private fun logoutAndRedirect(request: HttpServletRequest, response: HttpServletResponse) {
        SecurityContextHolder.clearContext()
        request.getSession(false)?.invalidate()
        response.sendRedirect("/no-access")
    }
}