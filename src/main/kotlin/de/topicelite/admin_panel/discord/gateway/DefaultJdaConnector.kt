package de.topicelite.admin_panel.discord.gateway

import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.JDABuilder
import net.dv8tion.jda.api.OnlineStatus
import net.dv8tion.jda.api.requests.GatewayIntent
import net.dv8tion.jda.api.utils.MemberCachePolicy
import net.dv8tion.jda.api.utils.cache.CacheFlag
import org.springframework.stereotype.Component
import java.util.concurrent.Executors

/**
 * The real JDA connection for [DiscordGateway]: intents, cache and the event thread. Listeners are
 * added by the gateway after `awaitReady()`, never here (Listener → Services → Gateway → Listener).
 * The intents to switch on in the developer portal: `docs/discord.md`.
 */
@Component
class DefaultJdaConnector : JdaConnector {

    override fun connect(token: String): JDA =
        JDABuilder.createDefault(token)
            .setStatus(OnlineStatus.ONLINE)
            .setMemberCachePolicy(MemberCachePolicy.ALL)
            .disableCache(CacheFlag.MEMBER_OVERRIDES, CacheFlag.EMOJI)
            // ⚠️ MESSAGE_CONTENT is privileged: without approval in the developer portal Discord refuses
            // the connection (gateway FAILED, the panel keeps running).
            .enableIntents(
                GatewayIntent.GUILD_MEMBERS,
                GatewayIntent.DIRECT_MESSAGE_REACTIONS,
                GatewayIntent.GUILD_VOICE_STATES,
                GatewayIntent.MESSAGE_CONTENT,
                GatewayIntent.GUILD_MODERATION,
                GatewayIntent.GUILD_INVITES,
                GatewayIntent.AUTO_MODERATION_EXECUTION,
            )
            .setAutoReconnect(true)
            // Own thread instead of the WebSocket read thread: a hanging handler would otherwise stall
            // heartbeats. Deliberately ONE thread: handlers rely on serial processing.
            .setEventPool(
                Executors.newSingleThreadExecutor { runnable ->
                    Thread(runnable, "JDA Event-Worker").apply { isDaemon = true }
                },
                true
            )
            .build()
            .awaitReady()
}
