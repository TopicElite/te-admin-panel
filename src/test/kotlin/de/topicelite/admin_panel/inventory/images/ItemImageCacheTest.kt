package de.topicelite.admin_panel.inventory.images

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ItemImageCacheTest {
    private var clock = 0L
    private val cache = ItemImageCache().also { it.now = { clock } }

    @Test
    fun `a found image is read once until it expires`() {
        var reads = 0
        val load = { reads++; byteArrayOf(1) }
        cache.get("live", "water.png", load)
        cache.get("live", "water.png", load)
        assertEquals(1, reads)

        clock += ItemImageCache.HIT_MILLIS
        cache.get("live", "water.png", load)
        assertEquals(2, reads)
    }

    @Test
    fun `a missing image is asked again sooner`() {
        var reads = 0
        val load = { reads++; null }
        assertNull(cache.get("live", "gone.png", load))
        cache.get("live", "gone.png", load)
        assertEquals(1, reads)
        clock += ItemImageCache.MISS_MILLIS
        cache.get("live", "gone.png", load)
        assertEquals(2, reads)
    }

    @Test
    fun `scopes are separate and an upload is remembered`() {
        cache.remember("live", "water.png", byteArrayOf(7))
        assertEquals(7, cache.get("live", "water.png") { error("not read") }!![0])
        assertNull(cache.get("other", "water.png") { null })
    }

    @Test
    fun `the oldest images go when the memory is full`() {
        val big = ByteArray((ItemImageCache.MAX_BYTES / 2).toInt())
        cache.remember("live", "a.png", big)
        cache.remember("live", "b.png", big)
        cache.remember("live", "c.png", big)
        var reads = 0
        cache.get("live", "a.png") { reads++; null }
        assertEquals(1, reads, "a.png was evicted")
        cache.get("live", "c.png") { reads++; null }
        assertEquals(1, reads, "c.png is still there")
    }
}
