package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import de.topicelite.admin_panel.modules.ModuleOwnership
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.settings.SettingsService
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Connection state of the Discord bot; shown as the message [labelKey]. */
enum class DiscordGatewayStatus : Translatable {
    NOT_CONFIGURED,
    CONNECTING,
    READY,
    FAILED,
    ;

    override val labelKey: String get() = "discord.status." + name.lowercase().replace('_', '-')
}

/** Token and guild from the settings; `null` while either is missing. */
data class DiscordCredentials(val token: String, val guildId: Long)

/**
 * Thrown by [DiscordGateway.requireGuild] while the bot is not connected. Controllers turn it into
 * the "bot not set up" page (`DiscordUnavailableHandler`), scheduled jobs into one log line
 * (`DiscordAwareSchedulingConfig`).
 */
class DiscordUnavailableException(val status: DiscordGatewayStatus) :
    RuntimeException("Discord bot is not connected ($status)")

/** Builds a JDA instance and waits until it is ready. Separate so tests run without network. */
fun interface JdaConnector {
    fun connect(token: String): JDA
}

/**
 * The single owner of the JDA connection.
 *
 * - Starts after the application is ready, as soon as token **and** guild ID are set, and rebuilds
 *   itself when one of them changes ([SettingChangedEvent]). The panel itself starts without a bot.
 * - Registers every [ListenerAdapter] bean on the new connection and then runs the
 *   [JdaReadyCallback]s (slash-command sync, start-up checks). Both only while their module is on
 *   (`BelongsToModule`): listeners are wrapped in a [ModuleGatedListener], callbacks of a switched-off
 *   module are skipped and run as soon as it is switched on.
 * - Callers get the guild through [guild] (nullable) or [requireGuild] (throws
 *   [DiscordUnavailableException]); [guildOrSkip] logs a skipped task once instead of on every call.
 *
 * Connecting runs on its own thread, never on the caller's: a wrong token must not block a
 * request or the start-up. Docs: `docs/discord.md`.
 */
@Component
class DiscordGateway internal constructor(
    private val credentials: () -> DiscordCredentials?,
    private val sendsToDiscordSetting: () -> Boolean,
    private val connector: JdaConnector,
    private val listeners: () -> List<Any>,
    private val readyCallbacks: () -> List<JdaReadyCallback>,
    private val executor: ExecutorService?,
) {
    @Autowired
    constructor(
        settings: SettingsService,
        connector: JdaConnector,
        listeners: ObjectProvider<ListenerAdapter>,
        readyCallbacks: ObjectProvider<JdaReadyCallback>,
        modules: ModuleService,
    ) : this(
        credentials = {
            val token = settings.find(DiscordSettings.BOT_TOKEN)?.takeIf { it.isNotBlank() }
            val guildId = settings.find(DiscordSettings.GUILD_ID)?.toLongOrNull()
            if (token != null && guildId != null) DiscordCredentials(token, guildId) else null
        },
        sendsToDiscordSetting = { settings.find(DiscordSettings.SENDS_TO_DISCORD) ?: true },
        connector = connector,
        listeners = {
            listeners.orderedStream().toList().map { listener -> ModuleGatedListener(listener) { modules.isEnabledFor(listener) } }
        },
        readyCallbacks = { readyCallbacks.orderedStream().toList().filter { modules.isEnabledFor(it) } },
        executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "discord-gateway").apply { isDaemon = true }
        },
    )

    private val log = LoggerFactory.getLogger(DiscordGateway::class.java)

    // Backing fields: Spring's Kotlin plugin opens this class, and open properties cannot have private setters
    @Volatile
    private var currentStatus: DiscordGatewayStatus = DiscordGatewayStatus.NOT_CONFIGURED

    @Volatile
    private var currentFailure: UiMessage? = null

    @Volatile
    private var statusSince: LocalDateTime = utcNow()

    val status: DiscordGatewayStatus get() = currentStatus

    /** Reason of the last failure for the settings page and the setup guide. Never contains the token. */
    val failure: UiMessage? get() = currentFailure

    /** When [status] last changed. */
    val since: LocalDateTime get() = statusSince

    @Volatile
    private var jda: JDA? = null

    @Volatile
    private var guildId: Long? = null

    /** Tasks already reported as skipped since the last READY — each is logged once. */
    private val skippedTasks = ConcurrentHashMap.newKeySet<String>()

    @EventListener(ApplicationReadyEvent::class)
    fun start() = reconnect()

    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key in DiscordSettings.CONNECTION_KEYS) reconnect()
    }

    /** A module was switched on: its ready callbacks catch up on what they missed while it was off. */
    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) {
        if (!event.enabled || !isReady()) return
        val callbacks = readyCallbacks().filter { ModuleOwnership.keyOf(it) == event.key }
        if (callbacks.isEmpty()) return
        onGatewayThread { runCallbacks(callbacks) }
    }

    /** Rebuilds the connection with the current settings (asynchronously in the running panel). */
    fun reconnect() = onGatewayThread { connectNow() }

    /** Without an executor (tests) the [action] runs right away. */
    private fun onGatewayThread(action: () -> Unit) {
        val pool = executor
        if (pool == null) action() else pool.execute(action)
    }

    @PreDestroy
    fun shutdown() {
        disconnect()
        executor?.shutdownNow()
    }

    fun isReady(): Boolean = status == DiscordGatewayStatus.READY

    /** The guild, or `null` while the bot is not connected. */
    fun guild(): Guild? {
        if (status != DiscordGatewayStatus.READY) return null
        val id = guildId ?: return null
        return jda?.getGuildById(id)
    }

    fun requireGuild(): Guild = guild() ?: throw DiscordUnavailableException(status)

    fun jda(): JDA? = if (status == DiscordGatewayStatus.READY) jda else null

    /**
     * The guild for a background [task]; `null` = skip. The first skip per task is logged, later
     * ones are silent until the bot was connected again.
     */
    fun guildOrSkip(task: String): Guild? {
        val guild = guild()
        if (guild == null && skippedTasks.add(task)) {
            log.info("{} skipped: Discord bot {}", task, status)
        }
        return guild
    }

    /**
     * Setting "This instance sends to Discord": posting, granting roles, answering interactions and
     * syncing slash commands. Off on an instance that shares its bot with another one.
     */
    fun sendsToDiscord(): Boolean = sendsToDiscordSetting()

    /** [sendsToDiscord] and connected, for callers that have something useful to do without Discord. */
    fun canSend(): Boolean = sendsToDiscord() && isReady()

    @Synchronized
    internal fun connectNow() {
        disconnect()
        val creds = credentials()
        if (creds == null) {
            setStatus(DiscordGatewayStatus.NOT_CONFIGURED, null)
            log.info("Discord bot not configured (token or server ID missing) - the Panel runs without Discord")
            return
        }
        setStatus(DiscordGatewayStatus.CONNECTING, null)
        log.info("Discord bot connecting to server {}", creds.guildId)
        val connected = try {
            connector.connect(creds.token)
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            fail(UiMessage("discord.failure.connect", reason), "connection failed: $reason")
            return
        }
        if (connected.getGuildById(creds.guildId) == null) {
            runCatching { connected.shutdownNow() }
            fail(UiMessage("discord.failure.not-member", creds.guildId.toString()), "the bot is not a member of server ${creds.guildId}")
            return
        }
        jda = connected
        guildId = creds.guildId
        connected.addEventListener(*listeners().toTypedArray())
        skippedTasks.clear()
        setStatus(DiscordGatewayStatus.READY, null)
        log.info("Discord bot connected")
        runCallbacks(readyCallbacks())
    }

    private fun runCallbacks(callbacks: List<JdaReadyCallback>) {
        callbacks.forEach { callback ->
            runCatching { callback.onJdaReady() }.onFailure {
                log.error("Startup task {} after the Discord connection failed", callback.javaClass.simpleName, it)
            }
        }
    }

    private fun fail(reason: UiMessage, logLine: String) {
        setStatus(DiscordGatewayStatus.FAILED, reason)
        log.warn("Discord bot: {}", logLine)
    }

    private fun setStatus(newStatus: DiscordGatewayStatus, reason: UiMessage?) {
        currentStatus = newStatus
        currentFailure = reason
        statusSince = utcNow()
    }

    private fun disconnect() {
        val old = jda ?: return
        jda = null
        guildId = null
        runCatching { old.shutdown() }.onFailure { log.warn("Old Discord connection not closed cleanly: {}", it.message) }
    }
}
