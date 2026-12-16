package de.topicelite.admin_panel.twitch.services

import com.github.twitch4j.TwitchClient
import com.github.twitch4j.TwitchClientBuilder
import com.github.twitch4j.helix.domain.User
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TwitchSettings
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service

/** The Twitch client was built anew or removed ([client] `null`); listeners register again. */
data class TwitchClientChangedEvent(val client: TwitchClient?)

/**
 * The only way to Helix. Holds the [TwitchClient], which exists only while the module `twitch` is on and
 * client ID and secret are set; it is rebuilt when those change, without a restart. Callers get empty
 * results instead of an exception while there is none.
 *
 * twitch4j manages the app access token itself (`TwitchHelixTokenManager`) once ID and secret are set.
 */
@Service
class TwitchHelixService(
    private val settings: SettingsService,
    private val modules: ModuleService,
    private val events: ApplicationEventPublisher,
) {
    private val logger = LoggerFactory.getLogger(TwitchHelixService::class.java)

    @Volatile private var current: TwitchClient? = null

    val client: TwitchClient? get() = current

    val available: Boolean
        get() = client != null

    @EventListener(ApplicationReadyEvent::class)
    fun connectOnStart() = rebuild()

    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key in TwitchSettings.CONNECTION_KEYS) rebuild()
    }

    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) {
        if (event.key == PanelModules.TWITCH.key) rebuild()
    }

    @Synchronized
    fun rebuild() {
        val old = current
        current = null
        old?.let { runCatching { it.close() } }
        val clientId = settings.text(TwitchSettings.CLIENT_ID)
        val clientSecret = settings.text(TwitchSettings.CLIENT_SECRET)
        if (modules.isEnabled(PanelModules.TWITCH) && clientId.isNotBlank() && clientSecret.isNotBlank()) {
            current = TwitchClientBuilder.builder()
                .withClientId(clientId)
                .withClientSecret(clientSecret)
                .withEnableHelix(true)
                .build()
            logger.info("Twitch client built")
        } else if (old != null) {
            logger.info("Twitch client removed")
        }
        if (old != null || current != null) events.publishEvent(TwitchClientChangedEvent(current))
    }

    @PreDestroy
    fun close() {
        current?.let { runCatching { it.close() } }
    }

    /** Looks a login up in Helix, so no streamer is created for a channel that does not exist. */
    fun findUserByLogin(loginName: String): User? {
        val helix = client?.helix ?: return null
        return try {
            requireUser(helix, loginName)
        } catch (e: Exception) {
            logger.warn("Helix lookup for '{}' failed: {}", loginName, e.message)
            null
        }
    }

    /** Like [findUserByLogin], but throws: the connection test shows the reason. */
    fun lookUpOrThrow(loginName: String): User? {
        val helix = client?.helix ?: error("Kein Twitch-Client: Modul aus oder Client-ID/-Secret fehlen.")
        return requireUser(helix, loginName)
    }

    private fun requireUser(helix: com.github.twitch4j.helix.TwitchHelix, loginName: String): User? =
        helix.getUsers(null, null, listOf(loginName.lowercase())).execute().users.firstOrNull()

    /**
     * Running streams of the given logins. Helix allows 100 logins per request, so the list is asked in
     * blocks of 100 — with the expected number of streamers that is one call per refresh.
     *
     * Returns login (lower case) → snapshot. Whoever is missing is offline.
     */
    fun getLiveStreams(loginNames: List<String>): Map<String, TwitchStreamSnapshot> {
        val helix = client?.helix ?: return emptyMap()
        if (loginNames.isEmpty()) return emptyMap()

        val result = mutableMapOf<String, TwitchStreamSnapshot>()
        loginNames.map { it.lowercase() }.chunked(100).forEach { chunk ->
            try {
                val streams = helix.getStreams(null, null, null, chunk.size, null, null, null, chunk)
                    .execute().streams
                streams.forEach { stream ->
                    val login = stream.userLogin.lowercase()
                    result[login] = TwitchStreamSnapshot.from(stream)
                }
            } catch (e: Exception) {
                logger.warn("Helix stream query failed ({} logins): {}", chunk.size, e.message)
            }
        }
        return result
    }
}
