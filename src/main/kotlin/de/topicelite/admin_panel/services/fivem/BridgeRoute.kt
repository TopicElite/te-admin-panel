package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.modules.ModuleGuardInterceptor
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * Which servers a bridge route serves. Every server with its own bridge key gets rights and settings;
 * player data stays with the main server, because the panel keeps one set of players, playtimes and events.
 */
enum class BridgeRouteKind {
    /** Rights, settings and checks: every configured server. */
    EVERY_SERVER,

    /** Player data: only the main server; other servers get 204 and nothing is stored. */
    MAIN_SERVER,
}

/**
 * Kind of a handler below `/api/fivem/…` or `/api/internal/…`, on the method or on the controller class.
 * Every such handler needs one (`BridgeRouteKindTest`); [BridgeRouteKindInterceptor] refuses a handler without it.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class BridgeRoute(val value: BridgeRouteKind)

/**
 * Drops requests of other servers to [BridgeRouteKind.MAIN_SERVER] routes with 204: te_bridge's event queue counts
 * a 2xx as delivered, so the test server's bridge neither repeats the event nor logs an error, and the
 * panel shows no refusal for an expected situation.
 */
@Component
class BridgeRouteKindInterceptor : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        if (handler !is HandlerMethod) return true
        val server = request.getAttribute(FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE) as? GameServer ?: return true
        val path = request.requestURI.removePrefix(request.contextPath.orEmpty())
        if (!ModuleGuardInterceptor.isBridgeRoute(path)) return true
        return when (kindOf(handler)) {
            BridgeRouteKind.EVERY_SERVER -> true
            BridgeRouteKind.MAIN_SERVER -> server.primaryServer.also { if (!it) response.status = HttpServletResponse.SC_NO_CONTENT }
            // Fail closed: a route nobody classified does not take another server's data
            null -> server.primaryServer.also { if (!it) response.status = HttpServletResponse.SC_NO_CONTENT }
        }
    }

    companion object {
        fun kindOf(handler: HandlerMethod): BridgeRouteKind? =
            (AnnotatedElementUtils.findMergedAnnotation(handler.method, BridgeRoute::class.java)
                ?: AnnotatedElementUtils.findMergedAnnotation(handler.beanType, BridgeRoute::class.java))?.value
    }
}
