package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.gameserver.GameDataPage
import de.topicelite.admin_panel.gameserver.GameDataServers
import de.topicelite.admin_panel.gameserver.PrimaryServer
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * Points [PrimaryServer.get] at the server the user picked ([GameDataServers]) while a handler of a [GameDataPage]
 * controller runs, view rendering included, and back to the main server afterwards. Other handlers are left alone.
 */
@Component
class GameDataServerInterceptor(
    private val primary: PrimaryServer,
    private val gameDataServers: GameDataServers,
) : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        primary.clearView()
        if (handler is HandlerMethod && AnnotatedElementUtils.hasAnnotation(handler.beanType, GameDataPage::class.java)) {
            primary.view(gameDataServers.picked(request.getSession(false)))
        }
        return true
    }

    override fun afterCompletion(request: HttpServletRequest, response: HttpServletResponse, handler: Any, ex: Exception?) {
        primary.clearView()
    }
}
