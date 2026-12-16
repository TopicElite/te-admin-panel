package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TwitchSettings
import org.slf4j.LoggerFactory
import org.springframework.scheduling.Trigger
import org.springframework.scheduling.annotation.SchedulingConfigurer
import org.springframework.scheduling.config.ScheduledTaskRegistrar
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant

/**
 * Gebündelter Abgleich aller überwachten Streamer: ein Helix-Call, danach je Streamer eine
 * Messung für die Historie und ein `reconcile` für Discord.
 *
 * Gleichzeitig das Sicherheitsnetz des Features — verpasst der ClientHelper ein Event (Neustart,
 * API-Hänger), korrigiert der nächste Durchlauf den Zustand von selbst. Die Event-Anbindung ist
 * damit nur eine Beschleunigung, keine harte Abhängigkeit.
 *
 * Seit v1.49.0 ist der Durchlauf zusätzlich die **einzige** Messquelle der Stream-Statistik
 * (`TwitchSessionService`) — deshalb der feste Takt und deshalb misst der Event-Pfad nicht mit.
 *
 * Der Takt kommt aus `twitch.refresh-interval-seconds` und wird vor jedem Durchlauf neu gelesen.
 */
@BelongsToModule("twitch")
@Service
class TwitchRefreshScheduler(
    private val helixService: TwitchHelixService,
    private val configService: TwitchNotifyConfigService,
    private val streamerService: TwitchStreamerService,
    private val notifyService: TwitchNotifyService,
    private val sessionService: TwitchSessionService,
    private val settings: SettingsService,
) : SchedulingConfigurer {

    private val logger = LoggerFactory.getLogger(TwitchRefreshScheduler::class.java)

    /** Fester Abstand statt Cron, eine Zeitzone spielt keine Rolle. Die erste Minute gibt JDA Zeit zum Hochlaufen. */
    override fun configureTasks(registrar: ScheduledTaskRegistrar) {
        registrar.addTriggerTask(::refreshActiveStreams, Trigger { context ->
            val last = context.lastCompletion() ?: return@Trigger Instant.now().plus(FIRST_RUN_DELAY)
            last.plusSeconds(settings.get(TwitchSettings.REFRESH_INTERVAL_SECONDS).toLong())
        })
    }

    fun refreshActiveStreams() {
        // Kein Client ohne aktives Modul `twitch` (TwitchHelixService) — der Trigger-Task läuft am Job-Wächter vorbei
        if (!helixService.available) return

        val streamers = streamerService.getEnabled()
        if (streamers.isEmpty()) return

        val config = configService.getConfig()
        val liveByLogin = helixService.getLiveStreams(streamers.map { it.loginName })

        streamers.forEach { streamer ->
            try {
                val snapshot = liveByLogin[streamer.loginName.lowercase()]

                // ⚠️ Aufzeichnen IMMER — auch wenn die Discord-Benachrichtigungen aus sind.
                // Hinge die Messung am selben Schalter, würde die Statistik still austrocknen,
                // sobald jemand die Posts abschaltet, und niemand würde es bemerken.
                sessionService.record(
                    streamer,
                    snapshot,
                    snapshot != null && configService.titleMatches(snapshot.title, config),
                )

                if (config.enabled) notifyService.reconcile(streamer, snapshot)
            } catch (e: Exception) {
                // Ein kaputter Streamer darf den Rest des Durchlaufs nicht mitreissen.
                logger.warn("Refresh for '{}' failed: {}", streamer.loginName, e.message, e)
            }
        }
    }

    private companion object {
        val FIRST_RUN_DELAY: Duration = Duration.ofMinutes(1)
    }
}
