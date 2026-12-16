package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.DiscordWelcomeConfig
import de.topicelite.admin_panel.discord.enums.DiscordJoinTrigger
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder
import org.springframework.stereotype.Service
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap

/**
 * Begrüßung, Willkommens-DM, Abschied und Auto-Rollen. Läuft auf dem JDA-Event-Thread: nur
 * `queue()`, gelesen wird nur die Konfigurationszeile. Jede öffentliche Methode prüft „sendet an
 * Discord“ selbst — eine zweite Instanz mit demselben Bot würde sonst doppelt begrüßen.
 */
@Service
class DiscordWelcomeService(
    private val discordGateway: DiscordGateway,
    private val welcomeConfigService: DiscordWelcomeConfigService,
    private val placeholderService: DiscordPlaceholderService,
    private val messageBuilder: DiscordCommunityMessageBuilder,
    private val roleCheckService: DiscordRoleCheckService,
    private val discordLogService: DiscordLogService,
    private val bot: BotTexts,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private val support = CommunityInteractionSupport(roleCheckService, discordLogService, bot)

    /** Zeitstempel der letzten Begrüßungen (gleitendes Fenster für den Flut-Schutz). */
    private val welcomeTimes = ArrayDeque<Long>()

    @Volatile
    private var lastFloodLog = 0L

    /**
     * Wegen Kontoalter gesperrte Neuzugänge (User-ID → Zeitpunkt). Der folgende Bann löst einen
     * Austritt aus — ohne diese Liste bekäme jemand eine Abschiedsnachricht, der nie begrüßt wurde.
     */
    private val recentlyBlocked = ConcurrentHashMap<DiscordId, Long>()

    fun onMemberJoined(member: Member, accountAgeBlocked: Boolean) {
        if (!discordGateway.sendsToDiscord()) return
        if (member.guild.idLong != guild.idLong) return
        if (accountAgeBlocked) {
            rememberBlocked(member.discordId)
            return
        }
        val config = welcomeConfigService.get()
        if (config.ignoreBots && member.user.isBot) return

        // AFTER_SCREENING fällt auf „sofort" zurück, wenn der Server keine Regel-Bestätigung hat.
        if (config.welcomeEnabled && (config.welcomeTrigger == DiscordJoinTrigger.ON_JOIN || !member.isPending)) {
            sendWelcome(config, member)
        }
        if (config.autoRolesEnabled && (config.autoRoleTrigger == DiscordJoinTrigger.ON_JOIN || !member.isPending)) {
            assignAutoRoles(config, member)
        }
        if (config.dmEnabled) {
            sendDm(config, member)
        }
    }

    /** Mitglied hat die Server-Regeln bestätigt (pending → false). */
    fun onMemberScreeningPassed(member: Member) {
        if (!discordGateway.sendsToDiscord()) return
        if (member.guild.idLong != guild.idLong) return
        if (recentlyBlocked.containsKey(member.discordId)) return
        val config = welcomeConfigService.get()
        if (config.ignoreBots && member.user.isBot) return

        if (config.welcomeEnabled && config.welcomeTrigger == DiscordJoinTrigger.AFTER_SCREENING) {
            sendWelcome(config, member)
        }
        if (config.autoRolesEnabled && config.autoRoleTrigger == DiscordJoinTrigger.AFTER_SCREENING) {
            assignAutoRoles(config, member)
        }
    }

    fun onMemberLeft(user: User, member: Member?) {
        if (!discordGateway.sendsToDiscord()) return
        if (member != null && member.guild.idLong != guild.idLong) return
        if (recentlyBlocked.remove(user.discordId) != null) return
        val config = welcomeConfigService.get()
        if (!config.leaveEnabled) return
        if (config.ignoreBots && user.isBot) return

        sendFarewell(config, user)
    }

    private fun sendFarewell(config: DiscordWelcomeConfig, user: User) {
        val channel = findChannel(config.leaveChannelId) ?: run {
            logError(bot.get("bot.community.welcome.log.leave-channel-missing"), listOf(bot.get("bot.community.welcome.log.channel-gone", config.leaveChannelId.toString())), user.discordId)
            return
        }
        val text = placeholderService.apply(config.leaveContent, placeholderService.contextFor(user))
            .trim().take(MAX_LEAVE_CHARS)
        if (text.isBlank()) return

        try {
            val message = MessageCreateBuilder()
                .useComponentsV2()
                .setComponents(TextDisplay.of(text))
                .setAllowedMentions(emptyList())
                .build()
            channel.sendMessage(message).queue(null) { error ->
                logError(bot.get("bot.community.welcome.log.leave-failed"), listOf(discordErrorText(bot, error)), user.discordId, channel.idLong)
            }
        } catch (e: Exception) {
            logError(bot.get("bot.community.welcome.log.leave-failed"), listOf(discordErrorText(bot, e)), user.discordId, channel.idLong)
        }
    }

    private fun sendWelcome(config: DiscordWelcomeConfig, member: Member) {
        val channel = findChannel(config.welcomeChannelId) ?: run {
            logError(bot.get("bot.community.welcome.log.welcome-channel-missing"), listOf(bot.get("bot.community.welcome.log.channel-gone", config.welcomeChannelId.toString())), member.discordId)
            return
        }
        if (!floodGuardAllows()) return

        try {
            val components = messageBuilder.build(config.design, placeholderService.contextFor(member), emptyList())
            if (components.isEmpty()) return
            val builder = MessageCreateBuilder()
                .useComponentsV2()
                .setComponents(components)
            if (config.pingUser) {
                // Nur das neue Mitglied darf gepingt werden — keine Rollen, kein @everyone.
                builder.setAllowedMentions(EnumSet.noneOf(Message.MentionType::class.java))
                builder.mentionUsers(member.id)
            } else {
                builder.setAllowedMentions(emptyList())
            }
            channel.sendMessage(builder.build()).queue(null) { error ->
                logError(bot.get("bot.community.welcome.log.welcome-failed"), listOf(discordErrorText(bot, error)), member.discordId, channel.idLong)
            }
        } catch (e: Exception) {
            // Synchron geworfen: fehlende Rechte oder ungültige Bausteine (Emoji/URL)
            logError(bot.get("bot.community.welcome.log.welcome-failed"), listOf(discordErrorText(bot, e)), member.discordId, channel.idLong)
        }
    }

    private fun assignAutoRoles(config: DiscordWelcomeConfig, member: Member) {
        val (assignable, skipped) = support.resolveRoles(guild, config.autoRoleIds.toList())
        val roles = assignable.filterNot { member.roles.contains(it) }
        if (skipped.isNotEmpty()) logError(bot.get("bot.community.welcome.log.auto-roles-skipped"), skipped, member.discordId)
        if (roles.isEmpty()) return

        try {
            guild.modifyMemberRoles(member, roles, emptyList()).reason(bot.get("bot.community.welcome.auto-role-reason")).queue(null) { error ->
                logError(bot.get("bot.community.welcome.log.auto-roles-failed"), listOf(discordErrorText(bot, error)), member.discordId)
            }
        } catch (e: Exception) {
            // HierarchyException / InsufficientPermissionException kommen synchron
            logError(bot.get("bot.community.welcome.log.auto-roles-failed"), listOf(discordErrorText(bot, e)), member.discordId)
        }
    }

    private fun sendDm(config: DiscordWelcomeConfig, member: Member) {
        val text = placeholderService.apply(config.dmContent, placeholderService.contextFor(member)).trim().take(MAX_DM_CHARS)
        if (text.isBlank()) return
        try {
            member.user.openPrivateChannel()
                .flatMap { it.sendMessage(text).setAllowedMentions(emptyList()) }
                .queue(null) { error ->
                    // DMs vom Server deaktiviert — normal, kein Fehler
                    if ((error as? ErrorResponseException)?.errorResponse != ErrorResponse.CANNOT_SEND_TO_USER) {
                        logger.warn("Welcome DM to {} failed: {}", member.idLong, error.message)
                    }
                }
        } catch (e: Exception) {
            logger.warn("Welcome DM to {} failed: {}", member.idLong, e.message)
        }
    }

    /** Höchstens [FLOOD_MAX] Begrüßungen je [FLOOD_WINDOW_MS]; Auto-Rollen laufen unabhängig weiter. */
    private fun floodGuardAllows(): Boolean {
        val now = System.currentTimeMillis()
        val allowed = synchronized(welcomeTimes) {
            while (welcomeTimes.isNotEmpty() && now - welcomeTimes.first() > FLOOD_WINDOW_MS) welcomeTimes.removeFirst()
            if (welcomeTimes.size >= FLOOD_MAX) {
                false
            } else {
                welcomeTimes.addLast(now)
                true
            }
        }
        if (!allowed && now - lastFloodLog > FLOOD_WINDOW_MS) {
            lastFloodLog = now
            logError(
                bot.get("bot.community.welcome.log.flood"),
                listOf(bot.get("bot.community.welcome.log.flood-line", FLOOD_MAX)),
                null,
            )
        }
        return allowed
    }

    private fun rememberBlocked(userId: DiscordId) {
        val now = System.currentTimeMillis()
        recentlyBlocked.entries.removeIf { now - it.value > BLOCKED_TTL_MS }
        recentlyBlocked[userId] = now
    }

    private fun findChannel(channelId: Long): GuildMessageChannel? =
        if (channelId == 0L) null else guild.getChannelById(GuildMessageChannel::class.java, channelId)

    private fun logError(title: String, lines: List<String>, userId: DiscordId?, channelId: Long? = null) =
        support.logError(title, lines, userId, WELCOME_PATH, channelId)

    companion object {
        private const val FLOOD_MAX = 20
        private const val FLOOD_WINDOW_MS = 60_000L
        private const val BLOCKED_TTL_MS = 10 * 60_000L
        private const val MAX_DM_CHARS = 2000
        private const val MAX_LEAVE_CHARS = 4000
        private const val WELCOME_PATH = "/admin/discord/community/welcome"
    }
}
