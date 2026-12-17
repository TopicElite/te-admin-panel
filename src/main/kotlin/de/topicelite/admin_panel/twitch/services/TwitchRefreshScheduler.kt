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
 * Batched refresh of all watched streamers: one Helix call, then per streamer one history sample and
 * one `reconcile` for Discord.
 *
 * Also the safety net: if the ClientHelper misses an event (restart, API hang), the next run fixes the
 * state, so events are only a speed-up.
 *
 * It is the only sample source of the stream statistics (`TwitchSessionService`), hence the fixed
 * interval and no sampling on the event path.
 *
 * The interval comes from `twitch.refresh-interval-seconds` and is re-read before every run.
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

    /** Fixed delay instead of cron, so no time zone is involved. The first minute gives JDA time to start. */
    override fun configureTasks(registrar: ScheduledTaskRegistrar) {
        registrar.addTriggerTask(::refreshActiveStreams, Trigger { context ->
            val last = context.lastCompletion() ?: return@Trigger Instant.now().plus(FIRST_RUN_DELAY)
            last.plusSeconds(settings.get(TwitchSettings.REFRESH_INTERVAL_SECONDS).toLong())
        })
    }

    fun refreshActiveStreams() {
        // No client without the `twitch` module; this trigger task bypasses the job guard
        if (!helixService.available) return

        val streamers = streamerService.getEnabled()
        if (streamers.isEmpty()) return

        val config = configService.getConfig()
        val liveByLogin = helixService.getLiveStreams(streamers.map { it.loginName })

        streamers.forEach { streamer ->
            try {
                val snapshot = liveByLogin[streamer.loginName.lowercase()]

                // Always record, even with Discord notifications off: otherwise the statistics
                // would silently stop as soon as someone disables the posts.
                sessionService.record(
                    streamer,
                    snapshot,
                    snapshot != null && configService.titleMatches(snapshot.title, config),
                )

                if (config.enabled) notifyService.reconcile(streamer, snapshot)
            } catch (e: Exception) {
                // One broken streamer must not abort the rest of the run.
                logger.warn("Refresh for '{}' failed: {}", streamer.loginName, e.message, e)
            }
        }
    }

    private companion object {
        val FIRST_RUN_DELAY: Duration = Duration.ofMinutes(1)
    }
}
