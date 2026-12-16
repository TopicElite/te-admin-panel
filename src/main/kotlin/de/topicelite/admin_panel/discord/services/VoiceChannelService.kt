package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.TemporaryVoiceChannel
import de.topicelite.admin_panel.discord.listeners.VoiceChannelListener
import de.topicelite.admin_panel.discord.repositories.TemporaryVoiceChannelRepository
import de.topicelite.admin_panel.discord.repositories.VoiceSupportParticipantRepository
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.support.SupportActivityService
import de.topicelite.admin_panel.utils.attachedGuildChannel
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.concrete.Category
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.exceptions.RateLimitedException
import org.springframework.stereotype.Service
import java.time.Duration
import java.util.concurrent.CompletionException
import de.topicelite.admin_panel.settings.HouseRuleSettings
import de.topicelite.admin_panel.settings.SettingsService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Die zwei Warteräume: Info-Kanal, Ping-Rolle und ob es Support ist (Name des Gesprächskanals: [label]). */
private enum class WaitRoom(
    val infoEvent: ChannelBindingEvent,
    val ping: RoleBindingPurpose,
    val isSupport: Boolean,
) {
    SUPPORT(ChannelBindingEvent.VOICE_SUPPORT_INFO, RoleBindingPurpose.VOICE_SUPPORT_PING, isSupport = true),
    ANALYSIS(ChannelBindingEvent.VOICE_ANALYSIS_INFO, RoleBindingPurpose.VOICE_ANALYSIS_PING, isSupport = false),
    ;

    fun label(bot: BotTexts): String = bot.get(if (isSupport) "bot.support.voice.room.support" else "bot.support.voice.room.analysis")
}

/** Temporäre Voice-Support-Kanäle, Warteraum-Erinnerung und `/voice open|close`. */
@Service
class VoiceChannelService (
    private val temporaryVoiceChannelRepository: TemporaryVoiceChannelRepository,
    private val voiceSupportParticipantRepository: VoiceSupportParticipantRepository,
    private val notificationService: NotificationService,
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val supportActivityService: SupportActivityService,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val settings: SettingsService,
    private val bot: BotTexts,
    ) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = org.slf4j.LoggerFactory.getLogger(VoiceChannelListener::class.java)
    private val waitReminderScheduler = Executors.newSingleThreadScheduledExecutor()
    // memberId -> Temp-Channel des LETZTEN Warteraum-Joins. Wer raus- und wieder reingeht,
    // bekommt einen neuen Channel; der alte Timer erkennt das hier und bleibt still.
    private val pendingWaitReminders = ConcurrentHashMap<DiscordId, Long>()

    fun getByChannelIdLong(channelId: Long) = temporaryVoiceChannelRepository.findByChannelId(channelId)
    fun getByMemberIdLong(memberId: DiscordId) = temporaryVoiceChannelRepository.findByMemberId(memberId.value)
    fun getAll() = temporaryVoiceChannelRepository.findAll()
    fun TemporaryVoiceChannel.save() = temporaryVoiceChannelRepository.save(this)
    fun TemporaryVoiceChannel.delete() = temporaryVoiceChannelRepository.delete(this)

    fun discordUserJoinedChannel(event: GuildVoiceUpdateEvent) {
        val joined = event.channelJoined?.idLong ?: return
        when (joined) {
            discordBindingService.channel(ChannelBindingEvent.VOICE_SUPPORT_WAIT) -> joinWaitRoom(event, WaitRoom.SUPPORT)
            discordBindingService.channel(ChannelBindingEvent.VOICE_ANALYSIS_WAIT) -> joinWaitRoom(event, WaitRoom.ANALYSIS)
        }
    }

    fun discordUserMoveChannel(event: GuildVoiceUpdateEvent) {
        val temporaryVoiceChannel = getByChannelIdLong(event.channelLeft?.idLong ?: return)?: return
        checkVoiceChannel(temporaryVoiceChannel)
    }

    fun discordUserLeftChannel(event: GuildVoiceUpdateEvent) {
        val temporaryVoiceChannelList = getByMemberIdLong(event.member.discordId)

        temporaryVoiceChannelList.forEach { temporaryVoiceChannel ->
            checkVoiceChannel(temporaryVoiceChannel)
        }

        val temporaryVoiceChannel = getByChannelIdLong(event.channelLeft?.idLong ?: return)?: return
        checkVoiceChannel(temporaryVoiceChannel)
    }

    fun checkVoiceChannels() {
        // Eine Instanz, die nicht sendet, löscht auch keine Kanäle
        if (!discordGateway.sendsToDiscord()) return
        getAll().forEach { temporaryVoiceChannel ->
            checkVoiceChannel(temporaryVoiceChannel)
        }
    }

    /** Ein verschwundener oder leerer Gesprächskanal ist beendet: Zähler hoch, Kanal und Zeile weg. */
    fun checkVoiceChannel(temporaryVoiceChannel: TemporaryVoiceChannel) {
        val voiceChannel = guild.getVoiceChannelById(temporaryVoiceChannel.channelId)
        if (voiceChannel != null && voiceChannel.members.isNotEmpty()) return

        if (temporaryVoiceChannel.isSupportChannel) incrementSupportCounts(temporaryVoiceChannel.channelId)
        voiceChannel?.delete()?.queue()
        temporaryVoiceChannel.delete()
    }

    private fun incrementSupportCounts(channelId: Long) {
        voiceSupportParticipantRepository.findByChannelIdLong(channelId)
            .filter { it.isSupporter }
            .forEach { supporter ->
                try {
                    val id = DiscordId.orNull(supporter.discordIdLong) ?: return@forEach
                    val user = userService.getByDiscordIdLong(id)
                    val webUser = webUserService.findByUserOrNull(user) ?: return@forEach
                    if (webUser.webUserActive && !webUser.blocked) {
                        supportActivityService.incrementVoiceSupportCount(webUser)
                    }
                } catch (_: Exception) {}
            }
    }

    private fun joinWaitRoom(event: GuildVoiceUpdateEvent, room: WaitRoom) {
        val member = event.member
        val textChannel = discordBindingService.textChannel(room.infoEvent) ?: return
        val category = discordBindingService.category(ChannelBindingEvent.VOICE_SUPPORT_CATEGORY) ?: return

        val label = room.label(bot)
        createTempVoiceChannel("$label | ${member.effectiveName}", category) { voiceChannel ->
            TemporaryVoiceChannel(voiceChannel.idLong, member.idLong, isSupportChannel = room.isSupport).save()
            notificationService.sendVoiceChannelJoin(textChannel, member, room.ping, label, voiceChannel.idLong, voiceChannel.jumpUrl)
            scheduleWaitReminder(member.discordId, event.channelJoined!!.idLong, voiceChannel.idLong, room.ping, label)
        }
    }

    /**
     * Bewusst `submit(false)` statt `queue()`: nach einer Channel-Sperre hielte JDAs Ratelimit-Speicher
     * jeden weiteren Versuch bis zum angekündigten Ende fest (Warum: `TicketOpening.createChannel`).
     */
    private fun createTempVoiceChannel(name: String, category: Category, onCreated: (VoiceChannel) -> Unit) {
        guild.createVoiceChannel(name, category).setPosition(1).submit(false)
            .thenAccept { onCreated(it) }
            .exceptionally { e ->
                val cause = (e as? CompletionException)?.cause ?: e
                if (cause is RateLimitedException) {
                    logger.warn("Temp voice channel '{}' not created: Discord channel rate limit ({} ms)", name, cause.retryAfter)
                } else {
                    logger.error("Temp voice channel '{}': creation or follow-up failed", name, cause)
                }
                null
            }
    }

    /**
     * Pingt das Team nach [waitReminderDelay] erneut, wenn der User dann **noch im Warteraum** sitzt.
     * Wurde er inzwischen gemovt, ist gegangen oder hat den Warteraum neu betreten, passiert nichts.
     * Timer leben nur im Speicher — ein Neustart verwirft offene Erinnerungen.
     */
    private fun scheduleWaitReminder(memberId: DiscordId, waitChannelIdLong: Long, tempChannelIdLong: Long, mentionRole: RoleBindingPurpose, channelName: String) {
        pendingWaitReminders[memberId] = tempChannelIdLong
        val delay = waitReminderDelay()
        waitReminderScheduler.schedule({
            try {
                if (!pendingWaitReminders.remove(memberId, tempChannelIdLong)) return@schedule
                val member = guild.getMemberById(memberId.value) ?: return@schedule
                if (member.voiceState?.channel?.idLong != waitChannelIdLong) return@schedule
                val voiceChannel = guild.getVoiceChannelById(tempChannelIdLong) ?: return@schedule
                val textChannel = discordBindingService.textChannel(ChannelBindingEvent.VOICE_WAIT_REMINDER) ?: return@schedule
                notificationService.sendVoiceChannelWaitReminder(textChannel, member, mentionRole, channelName, voiceChannel.idLong, voiceChannel.jumpUrl, delay.toMinutes())
            } catch (e: Exception) {
                logger.warn("Waiting room reminder for $memberId failed", e)
            }
        }, delay.toSeconds(), TimeUnit.SECONDS)
    }

    fun chooseVoiceChannelCommandFunction(event: SlashCommandInteractionEvent) {
        // Nur ein Kanal, den der Bot sieht: an einem verschleierten werfen Rechte und `manager` sofort.
        val voiceChannel = event.attachedGuildChannel() as? VoiceChannel
            ?: return event.replyEphemeral(bot.get("bot.support.voice.channel-not-visible"))
        if (getByChannelIdLong(voiceChannel.idLong) == null) return event.replyEphemeral(bot.get("bot.support.voice.not-support-channel"))
        when (event.subcommandName) {
            "close" -> {
                if (closeVoiceChannel(voiceChannel)) {
                    return event.replyEphemeral(bot.get("bot.support.voice.closed"))
                }
                event.replyEphemeral(bot.get("bot.support.voice.close-failed"))
            }
            "open" -> {
                if (openVoiceChannel(voiceChannel)) {
                    return event.replyEphemeral(bot.get("bot.support.voice.opened"))
                }
                event.replyEphemeral(bot.get("bot.support.voice.open-failed"))
            }
        }
    }

    fun closeVoiceChannel(voiceChannel: VoiceChannel): Boolean {
        val teamRoles = discordBindingService.guildRoles(RoleBindingPurpose.TEAM)
        if (teamRoles.isEmpty()) return false
        val alwaysAllowed = discordBindingService.guildRoles(RoleBindingPurpose.VOICE_ALWAYS_ACCESS)

        voiceChannel.members.filter { discordBindingService.isTeam(it) }.forEach { member ->
            voiceChannel.upsertPermissionOverride(member).grant(Permission.VOICE_CONNECT, Permission.VIEW_CHANNEL).queue()
        }
        alwaysAllowed.forEach { role ->
            voiceChannel.upsertPermissionOverride(role).grant(Permission.VOICE_CONNECT, Permission.VIEW_CHANNEL).queue()
        }

        (teamRoles - alwaysAllowed.toSet()).forEach { role ->
            voiceChannel
                .upsertPermissionOverride(role)
                .deny(Permission.VOICE_CONNECT)
                .queue()
        }
        return true
    }

    fun openVoiceChannel(voiceChannel: VoiceChannel): Boolean {
        voiceChannel.manager.sync().queue()
        return true
    }

    /** Wartet jemand so lange im Warteraum, wird das Team ein zweites Mal gepingt (setting, default 5 minutes). */
    private fun waitReminderDelay(): Duration =
        Duration.ofMinutes(settings.get(HouseRuleSettings.VOICE_WAIT_REMINDER_MINUTES).toLong())
}