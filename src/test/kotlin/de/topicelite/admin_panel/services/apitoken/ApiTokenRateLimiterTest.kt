package de.topicelite.admin_panel.services.apitoken

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ApiTokenRateLimiterTest {

    private var now = Instant.parse("2026-11-16T12:00:00Z")
    private val limiter = ApiTokenRateLimiter { now }

    @Test
    fun `bis zur Grenze erlaubt, danach Retry-After`() {
        repeat(3) { assertNull(limiter.tryAcquire("k", 3, 60)) }
        assertEquals(60L, limiter.tryAcquire("k", 3, 60))
    }

    @Test
    fun `das Fenster gleitet`() {
        repeat(3) { limiter.tryAcquire("k", 3, 60) }
        now = now.plusSeconds(59)
        assertNotNull(limiter.tryAcquire("k", 3, 60))
        now = now.plusSeconds(1)
        assertNull(limiter.tryAcquire("k", 3, 60))
    }

    @Test
    fun `Schluessel sind getrennt`() {
        repeat(3) { limiter.tryAcquire("req:1", 3, 60) }
        assertNull(limiter.tryAcquire("req:2", 3, 60))
    }

    @Test
    fun `abgewiesene Versuche zaehlen nicht mit`() {
        repeat(3) { limiter.tryAcquire("k", 3, 60) }
        repeat(5) { limiter.tryAcquire("k", 3, 60) }
        now = now.plusSeconds(60)
        repeat(3) { assertNull(limiter.tryAcquire("k", 3, 60)) }
    }
}
