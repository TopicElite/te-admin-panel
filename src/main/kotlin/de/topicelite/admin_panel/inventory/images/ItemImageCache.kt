package de.topicelite.admin_panel.inventory.images

import org.springframework.stereotype.Component
import java.util.concurrent.Semaphore

/**
 * Images read from a game server, kept in memory: every read is a file access, over SSH one connection
 * per image. Found images stay [HIT_MILLIS], missing ones [MISS_MILLIS]; at most [MAX_BYTES] in all
 * (least recently used goes first) and at most [MAX_PARALLEL_READS] reads at the same time, so an
 * inventory with fifty items does not open fifty connections at once.
 */
@Component
class ItemImageCache {
    private class Entry(val bytes: ByteArray?, val until: Long)

    private val entries = LinkedHashMap<String, Entry>(INITIAL_CAPACITY, LOAD_FACTOR, true)
    private var totalBytes = 0L
    private val reads = Semaphore(MAX_PARALLEL_READS)

    /** Clock in milliseconds; tests replace it. */
    internal var now: () -> Long = System::currentTimeMillis

    /** The image [name] of [scope], from memory or through [load] (`null` = not there). */
    fun get(scope: String, name: String, load: () -> ByteArray?): ByteArray? {
        val key = key(scope, name)
        fresh(key)?.let { return it.bytes }
        reads.acquire()
        try {
            // Another request may have read the same image while this one waited.
            fresh(key)?.let { return it.bytes }
            return load().also { put(key, it) }
        } finally {
            reads.release()
        }
    }

    /** After an upload: the new image is known without reading it back. */
    fun remember(scope: String, name: String, bytes: ByteArray) = put(key(scope, name), bytes)

    @Synchronized
    private fun fresh(key: String): Entry? = entries[key]?.takeIf { it.until > now() }

    @Synchronized
    private fun put(key: String, bytes: ByteArray?) {
        entries.remove(key)?.let { totalBytes -= it.bytes?.size ?: 0 }
        entries[key] = Entry(bytes, now() + if (bytes == null) MISS_MILLIS else HIT_MILLIS)
        totalBytes += bytes?.size ?: 0
        val iterator = entries.values.iterator()
        while (totalBytes > MAX_BYTES && iterator.hasNext()) {
            totalBytes -= iterator.next().bytes?.size ?: 0
            iterator.remove()
        }
    }

    private fun key(scope: String, name: String) = "$scope|$name"

    companion object {
        const val HIT_MILLIS = 10 * 60_000L
        const val MISS_MILLIS = 2 * 60_000L
        const val MAX_BYTES = 48L * 1024 * 1024
        const val MAX_PARALLEL_READS = 4
        private const val INITIAL_CAPACITY = 256
        private const val LOAD_FACTOR = 0.75f
    }
}
