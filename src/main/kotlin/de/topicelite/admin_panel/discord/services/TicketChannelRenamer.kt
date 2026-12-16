package de.topicelite.admin_panel.discord.services

import net.dv8tion.jda.api.entities.Guild
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Benennt Ticket-Kanäle um und hält dabei Discords Grenze von [RENAMES_PER_WINDOW] Umbenennungen
 * je [RENAME_WINDOW] und Kanal ein: ist sie erreicht, läuft die Umbenennung verzögert. Gebaut von
 * [TicketService].
 */
internal class TicketChannelRenamer(private val guild: () -> Guild) {
    private val logger = LoggerFactory.getLogger(TicketService::class.java)
    private val renameTimestamps = ConcurrentHashMap<Long, ArrayDeque<Instant>>()
    private val renameScheduler = Executors.newSingleThreadScheduledExecutor()

    /** [onDelayed] bekommt die geschätzte Wartezeit in Sekunden, wenn die Grenze erreicht ist; ein Fehler landet mit [failure] im Log. */
    fun rename(channelId: Long, name: String, failure: String, onDelayed: ((Long) -> Unit)? = null) {
        schedule(channelId, {
            guild().getTextChannelById(channelId)?.manager
                ?.setName(name)
                ?.queue(null) { logger.warn("$failure: ${it.message}") }
        }, onDelayed)
    }

    private fun schedule(channelId: Long, action: () -> Unit, onDelayed: ((Long) -> Unit)?) {
        val now = Instant.now()
        val timestamps = renameTimestamps.getOrPut(channelId) { ArrayDeque() }
        synchronized(timestamps) {
            val windowStart = now.minus(RENAME_WINDOW)
            while (timestamps.firstOrNull()?.isBefore(windowStart) == true) timestamps.removeFirst()

            if (timestamps.size < RENAMES_PER_WINDOW) {
                timestamps.addLast(now)
                action()
            } else {
                val retryAfterMs = Duration.between(now, timestamps.first().plus(RENAME_WINDOW))
                    .toMillis().coerceAtLeast(MIN_RETRY_MS)
                onDelayed?.invoke(retryAfterMs / 1000 + 1)
                renameScheduler.schedule({
                    synchronized(timestamps) { timestamps.addLast(Instant.now()) }
                    action()
                }, retryAfterMs + RETRY_MARGIN_MS, TimeUnit.MILLISECONDS)
            }
        }
    }

    companion object {
        private val RENAME_WINDOW: Duration = Duration.ofMinutes(10)
        private const val RENAMES_PER_WINDOW = 2
        private const val MIN_RETRY_MS = 1000L
        private const val RETRY_MARGIN_MS = 500L

        private val CLAIMER_SUFFIX_FORBIDDEN = Regex("[^a-z0-9äöüß\\-_]")
        private val REPEATED_DASHES = Regex("-{2,}")

        /** Kürzel des Bearbeiters für den Kanalnamen: der Teil nach einem Kürzel wie „TE | ", sonst die ersten fünf Zeichen. */
        fun claimerSuffix(effectiveName: String): String {
            val afterPipe = effectiveName.substringAfter("| ", missingDelimiterValue = "")
            return if (afterPipe.isNotBlank()) afterPipe.trim() else effectiveName.take(5)
        }

        /** Kanalname mit Kürzel; `null`, wenn vom Kürzel nichts Erlaubtes übrig bleibt. */
        fun nameWithSuffix(baseName: String, suffix: String): String? {
            val cleanSuffix = suffix
                .lowercase()
                .replace(' ', '-')
                .replace(CLAIMER_SUFFIX_FORBIDDEN, "")
                .replace(REPEATED_DASHES, "-")
                .trim('-')
            if (cleanSuffix.isBlank()) return null
            return "$baseName-$cleanSuffix".take(TicketCommandModals.CHANNEL_NAME_MAX)
        }
    }
}
