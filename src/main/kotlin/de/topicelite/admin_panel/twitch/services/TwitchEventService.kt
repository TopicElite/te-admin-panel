package de.topicelite.admin_panel.twitch.services

import com.github.twitch4j.events.ChannelChangeGameEvent
import com.github.twitch4j.events.ChannelChangeTitleEvent
import com.github.twitch4j.events.ChannelGoLiveEvent
import com.github.twitch4j.events.ChannelGoOfflineEvent
import com.github.twitch4j.helix.domain.Stream
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service

/**
 * Anbindung der ClientHelper-Events. Reine Beschleunigung: ohne sie greift der
 * [TwitchRefreshScheduler] weiterhin, nur eben verzögert.
 */
@Service
class TwitchEventService(
    private val helixService: TwitchHelixService,
    private val configService: TwitchNotifyConfigService,
    private val streamerService: TwitchStreamerService,
    private val notifyService: TwitchNotifyService,
) {

    private val logger = LoggerFactory.getLogger(TwitchEventService::class.java)

    /** A new client starts without listeners; an old one is closed with its listeners. */
    @EventListener
    fun registerListeners(event: TwitchClientChangedEvent) {
        val client = event.client ?: return

        val logins = streamerService.getEnabled().map { it.loginName }
        if (logins.isNotEmpty()) {
            client.clientHelper.enableStreamEventListener(logins)
            logger.info("Twitch stream listeners enabled for {} streamers", logins.size)
        }

        val events = client.eventManager
        events.onEvent(ChannelGoLiveEvent::class.java) { handle(it.channel.name, it.stream) }
        events.onEvent(ChannelGoOfflineEvent::class.java) { handle(it.channel.name, null) }
        events.onEvent(ChannelChangeTitleEvent::class.java) { handle(it.channel.name, it.stream, it.title) }
        events.onEvent(ChannelChangeGameEvent::class.java) { handle(it.channel.name, it.stream) }
    }

    /** Neuen Streamer in die Überwachung aufnehmen (nach dem Anlegen/Aktivieren im Panel). */
    fun watch(loginName: String) {
        val helper = helixService.client?.clientHelper ?: return
        runCatching { helper.enableStreamEventListener(loginName) }
            .onFailure { logger.warn("Could not enable listener for '{}': {}", loginName, it.message) }
    }

    /** Überwachung beenden (Deaktivieren/Löschen im Panel). */
    fun unwatch(loginName: String) {
        val helper = helixService.client?.clientHelper ?: return
        runCatching { helper.disableStreamEventListener(loginName) }
            .onFailure { logger.warn("Could not disable listener for '{}': {}", loginName, it.message) }
    }

    private fun handle(loginName: String?, stream: Stream?, titleOverride: String? = null) {
        if (loginName == null) return
        if (!configService.getConfig().enabled) return

        val streamer: TwitchStreamer = streamerService.findByLogin(loginName).orElse(null) ?: return
        if (!streamer.enabled) return

        val snapshot = stream?.let { TwitchStreamSnapshot.from(it) }
            ?.let { if (titleOverride != null) it.copy(title = titleOverride) else it }

        try {
            notifyService.reconcile(streamer, snapshot)
        } catch (e: Exception) {
            logger.warn("Reconcile from Twitch event for '{}' failed: {}", loginName, e.message, e)
        }
    }
}
