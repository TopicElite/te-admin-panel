package de.topicelite.admin_panel.modules

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor

/**
 * Answers every route of a switched-off module with 404, as if it did not exist (security measure
 * S11). Registered for all paths in `WebConfig`, including `/api/v1/…`, which the session
 * interceptor leaves out.
 *
 * Bridge routes ([BRIDGE_PREFIXES], called by te_bridge, signed with the server's bridge key) answer **204** instead:
 * the event queue of the bridge counts a 2xx as delivered and drops the event without a console error,
 * a lookup gets no data. A 404 there would be logged by the game server on every event.
 */
@Component
class ModuleGuardInterceptor(
    private val moduleService: ModuleService,
) : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val path = request.requestURI.removePrefix(request.contextPath)
        if (!moduleService.isRouteBlocked(path)) return true
        if (isBridgeRoute(path)) response.status = HttpServletResponse.SC_NO_CONTENT
        else response.sendError(HttpServletResponse.SC_NOT_FOUND)
        return false
    }

    companion object {
        val BRIDGE_PREFIXES = listOf("/api/fivem/", "/api/internal/")

        fun isBridgeRoute(path: String): Boolean = BRIDGE_PREFIXES.any { path.startsWith(it) }
    }
}
