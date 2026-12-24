package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.driver.controllers.api.FiveMApiController
import de.topicelite.admin_panel.driver.controllers.api.InternalGroupController
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.modules.ModuleGuardInterceptor
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.stereotype.Controller
import org.springframework.util.AntPathMatcher
import org.springframework.util.ClassUtils
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.method.HandlerMethod
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Every bridge route says whether another server may use it ([BridgeRoute]); a new route without a kind fails
 * here instead of quietly taking (or refusing) a test server's data.
 */
class BridgeRouteKindTest {

    private val matcher = AntPathMatcher()

    private val bridgeHandlers: List<Pair<Class<*>, java.lang.reflect.Method>> by lazy {
        ClassPathScanningCandidateComponentProvider(false)
            .apply { addIncludeFilter(AnnotationTypeFilter(Controller::class.java)) }
            .findCandidateComponents("de.topicelite.admin_panel")
            .map { ClassUtils.forName(it.beanClassName!!, javaClass.classLoader) }
            .filterNot { it.protectionDomain.codeSource.location.path.contains("/test/") }
            .flatMap { type -> type.declaredMethods.filter { method -> pathsOf(type, method).any(ModuleGuardInterceptor::isBridgeRoute) }.map { type to it } }
    }

    @Test
    fun `every bridge route has a kind`() {
        assertTrue(bridgeHandlers.size >= 35, "only ${bridgeHandlers.size} bridge routes found")
        val missing = bridgeHandlers.filter { (type, method) -> kind(type, method) == null }.map { (type, method) -> "${type.simpleName}.${method.name}" }
        assertTrue(missing.isEmpty(), "bridge routes without @BridgeRoute: $missing")
    }

    @Test
    fun `rights come from every server, player data only from the main server`() {
        val kinds = bridgeHandlers.associate { (type, method) -> pathsOf(type, method).first() to kind(type, method) }
        listOf("/api/internal/admin/rank/{discordId}", "/api/internal/admin/char-config", "/api/internal/admin/group-sync",
            "/api/fivem/player/connect/check", "/api/internal/admin/maintenance", "/api/internal/admin/team-action")
            .forEach { assertEquals(BridgeRouteKind.EVERY_SERVER, kinds[it], it) }
        listOf("/api/fivem/player/join", "/api/fivem/player/list", "/api/fivem/character/join", "/api/fivem/staff/duty/sync",
            "/api/fivem/report/create", "/api/fivem/player/positions")
            .forEach { assertEquals(BridgeRouteKind.MAIN_SERVER, kinds[it], it) }
    }

    @Test
    fun `another server gets 204 on player data and passes on rights`() {
        val interceptor = BridgeRouteKindInterceptor()
        val test = GameServer().apply { key = "test"; id = 2 }
        val main = GameServer().apply { key = "live"; id = 1; primaryServer = true }
        val join = HandlerMethod(FiveMApiController::class.java, FiveMApiController::class.java.methods.first { it.name == "onPlayerConnect" })
        val rights = HandlerMethod(InternalGroupController::class.java, InternalGroupController::class.java.methods.first { it.name == "getUserConfig" })

        val dropped = MockHttpServletResponse()
        assertFalse(interceptor.preHandle(request("/api/fivem/player/join", test), dropped, join))
        assertEquals(204, dropped.status)
        assertTrue(interceptor.preHandle(request("/api/fivem/player/join", main), MockHttpServletResponse(), join))
        assertTrue(interceptor.preHandle(request("/api/internal/admin/user-config/1", test), MockHttpServletResponse(), rights))
    }

    private fun request(path: String, server: GameServer) = MockHttpServletRequest("POST", path).apply {
        setAttribute(FiveMApiKeyFilterService.SERVER_ENTITY_ATTRIBUTE, server)
    }

    private fun kind(type: Class<*>, method: java.lang.reflect.Method): BridgeRouteKind? =
        (AnnotatedElementUtils.findMergedAnnotation(method, BridgeRoute::class.java)
            ?: AnnotatedElementUtils.findMergedAnnotation(type, BridgeRoute::class.java))?.value

    private fun pathsOf(type: Class<*>, method: java.lang.reflect.Method): List<String> {
        val mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping::class.java) ?: return emptyList()
        val prefixes = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping::class.java)?.path?.takeIf { it.isNotEmpty() } ?: arrayOf("")
        val paths = mapping.path.takeIf { it.isNotEmpty() } ?: arrayOf("")
        return prefixes.flatMap { prefix -> paths.map { matcher.combine(prefix, it) } }
    }
}
