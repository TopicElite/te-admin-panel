package de.topicelite.admin_panel.discord.services

import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicLong

/**
 * Unveränderlicher Speicher-Stand einer Community-Konfiguration für den Klickpfad vor `replyModal`
 * (Discords 3-Sekunden-Frist: davor kein DB-Zugriff).
 *
 * - [get] liefert den Stand aus dem Speicher; fehlt er (Start, gerade gespeichert, Ladefehler),
 *   wird einmal synchron geladen — ein kurzer Lesezugriff als Notfall-Weg.
 * - [invalidateAfterCommit] verwirft den Stand **nach** dem Commit der laufenden Transaktion und
 *   lädt ihn auf einem eigenen Thread neu (nicht im `afterCommit`-Callback selbst: dort hängt noch
 *   der alte EntityManager am Thread). Ohne Transaktion passiert das sofort.
 * - Ein Ladevorgang, der vor dem Verwerfen begann, schreibt seinen (alten) Stand nicht mehr zurück.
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

    /** Lädt neu und merkt den Stand, sofern zwischendurch nichts verworfen wurde. */
    fun load(): T {
        val gen = generation.get()
        val loaded = loader()
        synchronized(lock) {
            if (generation.get() == gen) value = loaded
        }
        return loaded
    }

    /** Beim Start: Stand vorab laden, Fehler nur loggen (der Klick lädt dann selbst). */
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
