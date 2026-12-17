package de.topicelite.admin_panel.discord.services

import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicLong

/**
 * Immutable in-memory state of a community configuration for the click path before `replyModal`
 * (Discord's 3-second deadline: no DB access before it).
 *
 * - [get] returns the in-memory state; if missing (startup, just saved, load error) it loads once
 *   synchronously, a short read as emergency path.
 * - [invalidateAfterCommit] drops the state **after** the current transaction commits and reloads it
 *   on its own thread (not in the `afterCommit` callback itself: the old EntityManager is still bound
 *   to the thread there). Without a transaction this happens immediately.
 * - A load that started before the invalidation does not write back its (stale) state.
 */
class DiscordCommunitySnapshotCache<T : Any>(
    private val name: String,
    private val loader: () -> T,
) {
    private val logger = LoggerFactory.getLogger(DiscordCommunitySnapshotCache::class.java)
    private val lock = Any()
    private val generation = AtomicLong()

    @Volatile
    private var value: T? = null

    fun get(): T = value ?: load()

    /** Reloads and stores the state unless it was invalidated in the meantime. */
    fun load(): T {
        val gen = generation.get()
        val loaded = loader()
        synchronized(lock) {
            if (generation.get() == gen) value = loaded
        }
        return loaded
    }

    /** At startup: preload the state, only log errors (the click then loads it itself). */
    fun warmUp() {
        try {
            load()
        } catch (e: Exception) {
            logger.warn("{}: preloading failed: {}", name, e.message)
        }
    }

    fun invalidateAfterCommit() {
        val action = {
            synchronized(lock) {
                generation.incrementAndGet()
                value = null
            }
            CompletableFuture.runAsync {
                try {
                    load()
                } catch (e: Exception) {
                    logger.warn("{}: reload after saving failed: {}", name, e.message)
                }
            }
            Unit
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() {
                    action()
                }
            })
        } else {
            action()
        }
    }
}
