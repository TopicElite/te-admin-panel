package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.services.support.SupportWeeklySnapshotService
import de.topicelite.admin_panel.settings.TestSettings
import org.junit.jupiter.api.Test
import org.springframework.aop.framework.ProxyFactory
import org.springframework.aop.support.DefaultPointcutAdvisor
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.scheduling.annotation.Scheduled
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A switched-off module runs no jobs and its bridge routes answer 204, its pages 404. */
class ModuleJobGuardTest {

    open class SampleJobs {
        var polls = 0
        var cleanups = 0

        @Scheduled(fixedDelay = 60_000)
        @BelongsToModule("twitch")
        open fun poll() { polls++ }

        @Scheduled(fixedDelay = 60_000)
        @BelongsToModule("twitch", runsWhenOff = true)
        open fun cleanup() { cleanups++ }

        @BelongsToModule("twitch")
        open fun lookUp(): String = "answer"
    }

    private fun proxied(target: SampleJobs, modules: ModuleService): SampleJobs = ProxyFactory(target).apply {
        isProxyTargetClass = true
        addAdvisor(DefaultPointcutAdvisor(ModuleJobGuard.ScheduledJobs, ModuleJobGuard { modules }))
    }.proxy as SampleJobs

    @Test
    fun `a job of a switched-off module does not run`() {
        val target = SampleJobs()
        val jobs = proxied(target, TestSettings.modules("users"))

        jobs.poll()

        assertEquals(0, target.polls)
    }

    @Test
    fun `a job of an active module runs`() {
        val target = SampleJobs()
        val jobs = proxied(target, TestSettings.modules("twitch"))

        jobs.poll()

        assertEquals(1, target.polls)
    }

    @Test
    fun `clean-ups and ordinary calls are not held back`() {
        val target = SampleJobs()
        val jobs = proxied(target, TestSettings.modules("users"))

        jobs.cleanup()

        assertEquals(1, target.cleanups)
        assertEquals("answer", jobs.lookUp())
    }

    @Test
    fun `the pointcut picks the panel's scheduled jobs only`() {
        val type = SupportWeeklySnapshotService::class.java
        assertTrue(ModuleJobGuard.ScheduledJobs.matches(type.getMethod("weeklyRollover"), type))
        assertFalse(ModuleJobGuard.ScheduledJobs.matches(type.getMethod("toString"), type))
        assertEquals("support-activity", ModuleOwnership.of(type.getMethod("weeklyRollover"), type)?.key)
    }

    @Test
    fun `bridge routes of a switched-off module answer 204, pages 404`() {
        val guard = ModuleGuardInterceptor(TestSettings.modules("panel", "users"))

        fun status(path: String): Int {
            val response = MockHttpServletResponse()
            val passes = guard.preHandle(MockHttpServletRequest("POST", path), response, Any())
            return if (passes) 200 else response.status
        }

        assertEquals(204, status("/api/fivem/player/positions"))
        assertEquals(204, status("/api/internal/admin/rank/123"))
        assertEquals(404, status("/livemap"))
        assertEquals(200, status("/api/fivem/player/connect/check"))
        assertEquals(200, status("/settings/modules"))
    }
}
