package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.entities.FactionAnnouncement
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.entities.UserObservationHistory
import de.topicelite.admin_panel.entities.UserTempBan
import de.topicelite.admin_panel.entities.UserWarn
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.DiscordSanctionType
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.security.CheaterStatsServerEntry
import de.topicelite.admin_panel.utils.ChangelogLines
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.awt.Color
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/**
 * Team notifications and player notices in Discord. Title, color, images and footer of every message
 * come from its template ([DiscordMessageKind], Settings → Discord → Vorlagen); this class supplies the
 * placeholder values and what the template cannot express (lists, buttons).
 */
@Service
class NotificationService(
    private val mainConfig: MainConfig,
    private val discordBindingService: DiscordBindingService,
    private val fiveMUserRepository: FiveMUserRepository,
    private val discordGateway: DiscordGateway,
    private val ticketSystemConfigService: TicketSystemConfigService,
    private val templates: DiscordTemplateService,
    private val bot: BotTexts,
) {
    /** `null` while the bot is not connected — every notification is then skipped silently. */
    private val guild: Guild? get() = discordGateway.guild()

    /** Target channel of [event], or `null` when this instance does not send or no channel is bound. */
    private fun channelFor(event: ChannelBindingEvent): TextChannel? =
        if (discordGateway.sendsToDiscord()) discordBindingService.textChannel(event) else null

    private fun getLastFivemName(user: User?): String {
        val userId = user?.id ?: return "N/A"
        return fiveMUserRepository.findFivemNamesByUserId(userId).lastOrNull() ?: "N/A"
    }

    private fun send(channel: MessageChannel, kind: DiscordMessageKind, values: Map<String, String>, extras: List<ContainerChildComponent> = emptyList()) {
        channel.sendMessage("")
            .useComponentsV2()
            .setComponents(templates.container(kind, values, extras))
            .queue()
    }

    /** Link button to a panel page, or nothing when no panel address is configured. */
    private fun panelButton(path: String, label: String): List<ContainerChildComponent> =
        if (mainConfig.domain.isBlank()) emptyList()
        else listOf(Separator.createDivider(Separator.Spacing.SMALL), ActionRow.of(Button.link("${mainConfig.domain}$path", label)))

    private fun profileButton(discordId: DiscordId?): List<ContainerChildComponent> =
        if (discordId == null) emptyList() else panelButton("/user/$discordId/view", bot.get("bot.tickets.notify.button.profile"))

    private fun playerValues(user: User?): Map<String, String> = mapOf(
        "player.mention" to mention(DiscordId.orNull(user?.discordIdLong)),
        "player.id" to user?.discordIdLong?.toString().orEmpty(),
        "player.name" to user?.username.orEmpty(),
        "player.fivem" to getLastFivemName(user),
    )

    private fun staffValues(user: User?): Map<String, String> = mapOf(
        "staff.mention" to mention(DiscordId.orNull(user?.discordIdLong)),
        "staff.name" to user?.username.orEmpty(),
    )

    private fun dividedText(text: String): List<ContainerChildComponent> =
        listOf(Separator.createDivider(Separator.Spacing.SMALL), TextDisplay.of(text))

    private fun mention(discordId: DiscordId?): String = discordId?.let { "<@$it>" }.orEmpty()

    @Async
    fun sendSecurityBanNotification(user: User, reason: String, additionalInfo: Map<String, Any>, cheaterStatsData: List<CheaterStatsServerEntry>? = null) {
        val textChannel = channelFor(ChannelBindingEvent.SECURITY_BAN) ?: return
        val details = NotificationTexts.securityBanDetails(bot, additionalInfo, cheaterStatsData)
        val servers = cheaterStatsData.orEmpty()
            .mapIndexed { index, entry -> NotificationTexts.cheaterStatsServer(bot, index, entry) }
            .flatMap(::dividedText)
        send(textChannel, DiscordMessageKind.SECURITY_BAN, playerValues(user) + mapOf("reason" to reason, "details" to details), servers)
    }

    /**
     * A player stood out but got in (stage "only report") or was turned away without a ban ([blocked]).
     * A ban reports through [sendSecurityBanNotification], otherwise the channel would show it twice.
     */
    @Async
    fun sendCheaterStatsPlayerFlagged(
        user: User,
        findings: List<String>,
        blocked: Boolean,
    ) {
        if (findings.isEmpty()) return
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_PLAYER_FLAGGED) ?: return
        val kind = if (blocked) DiscordMessageKind.PLAYER_BLOCKED else DiscordMessageKind.PLAYER_FLAGGED
        send(
            textChannel, kind,
            playerValues(user) + ("findings" to findings.joinToString("\n") { "- $it" }),
            panelButton("/user/${user.discordIdLong}/view", bot.get("bot.tickets.notify.button.user-file")),
        )
    }

    @Async
    fun sendTokenExpiredWarning() {
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_TOKEN) ?: return
        send(textChannel, DiscordMessageKind.CHEATERSTATS_TOKEN_EXPIRED, emptyMap(), panelButton("/admin/config/cheaterstats", bot.get("bot.tickets.notify.button.config")))
    }

    @Async
    fun sendCheaterStatsApiUnavailable() {
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_UNAVAILABLE) ?: return
        send(textChannel, DiscordMessageKind.CHEATERSTATS_UNAVAILABLE, emptyMap(), panelButton("/admin/config/cheaterstats/errors", bot.get("bot.tickets.notify.button.errors")))
    }

    @Async
    fun sendCheaterStatsApiRestored() {
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_UNAVAILABLE) ?: return
        send(textChannel, DiscordMessageKind.CHEATERSTATS_RESTORED, emptyMap())
    }

    /** An API error prepared for the CheaterStats support: endpoint, status, **how often**, and what came back. */
    @Async
    fun sendCheaterStatsApiError(
        endpointName: String,
        endpointPath: String,
        errorTypeName: String,
        hint: String,
        httpStatus: Int?,
        message: String,
        responseBody: String?,
        affectedDiscordId: DiscordId?,
        occurrenceCount: Int,
    ) {
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_API_ERROR) ?: return
        val details = NotificationTexts.apiErrorDetails(bot, endpointName, endpointPath, errorTypeName, httpStatus, message, affectedDiscordId, occurrenceCount)
        val extras = mutableListOf<ContainerChildComponent>()
        if (!responseBody.isNullOrBlank()) extras += dividedText(NotificationTexts.responseBody(bot, responseBody))
        extras += panelButton("/admin/config/cheaterstats/errors", bot.get("bot.tickets.notify.button.errors"))
        send(textChannel, DiscordMessageKind.CHEATERSTATS_API_ERROR, mapOf("details" to details, "hint" to hint), extras)
    }

    /**
     * Warning when the token quota runs low. Kept apart from [sendTokenExpiringSoon]: an **expiring** key
     * and a **used-up** quota need different reactions (renew vs. top up) and happen independently.
     */
    @Async
    fun sendCheaterStatsQuotaWarning(
        usagePercent: Double,
        tokensUsed: Int?,
        tokensLimit: Int?,
        tokensRemaining: Int?,
        resetAt: String?,
        @Suppress("UNUSED_PARAMETER") severity: String,
    ) {
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_TOKEN) ?: return
        val usage = "${templates.decimal(usagePercent)} %" + if (tokensUsed != null && tokensLimit != null) " ($tokensUsed / $tokensLimit)" else ""
        val values = mapOf(
            "state" to templates.value(if (usagePercent >= 100.0) "quota.used-up" else "quota.running-low"),
            "usage" to usage,
            "remaining" to tokensRemaining?.toString().orEmpty(),
            "reset" to resetAt.orEmpty(),
        )
        send(textChannel, DiscordMessageKind.CHEATERSTATS_QUOTA, values, panelButton("/admin/config/cheaterstats/usage", bot.get("bot.tickets.notify.button.usage")))
    }

    @Async
    fun sendTokenExpiringSoon(daysUntilExpiry: Long, @Suppress("UNUSED_PARAMETER") severity: String) {
        val textChannel = channelFor(ChannelBindingEvent.CHEATERSTATS_TOKEN) ?: return
        send(
            textChannel, DiscordMessageKind.CHEATERSTATS_TOKEN_EXPIRING, mapOf("days" to daysUntilExpiry.toString()),
            panelButton("/admin/config/cheaterstats", bot.get("bot.tickets.notify.button.config")),
        )
    }

    fun sendObservationPlayerJoin(user: User, analyse: Boolean = false) {
        val event = if (analyse) ChannelBindingEvent.ANALYSIS_OBSERVATION_PLAYER_JOINED else ChannelBindingEvent.OBSERVATION_PLAYER_JOINED
        val textChannel = channelFor(event) ?: return
        val values = playerValues(user) + mapOf(
            "player.fivem" to (user.fiveMUser?.activeName ?: "N/A"),
            "fivem.id" to (user.fiveMUser?.activeId ?: "N/A"),
            "ping" to discordBindingService.mention(RoleBindingPurpose.TEAM_PING),
        )
        send(textChannel, DiscordMessageKind.OBSERVATION_ONLINE, values, profileButton(DiscordId.orNull(user.discordIdLong)))
    }

    /**
     * Footer value of the ban messages. [delayedFrom] = real time of a ban delivered late (event queue of
     * te_bridge while the panel was unreachable); the message says so.
     */
    private fun delayedNote(delayedFrom: LocalDateTime?): String =
        delayedFrom?.let { templates.value("delayed", mapOf("time" to DiscordTimestamps.full(it))) }.orEmpty()

    private fun discordTime(time: LocalDateTime): String = DiscordTimestamps.full(time)

    /** [delayedFrom] see [delayedNote]; `null` = live. */
    @Transactional(readOnly = true)
    fun sendUserPermBanned(userBan: UserBan, delayedFrom: LocalDateTime? = null) {
        val textChannel = channelFor(ChannelBindingEvent.USER_BANNED) ?: return
        val values = playerValues(userBan.affectedUser) + staffValues(userBan.fromUser) +
            mapOf("reason" to userBan.reason.orEmpty(), "delayed" to delayedNote(delayedFrom))
        send(textChannel, DiscordMessageKind.PLAYER_BANNED, values, profileButton(DiscordId.orNull(userBan.affectedUser?.discordIdLong)))
    }

    /** [delayedFrom] see [delayedNote]; `null` = live. */
    @Transactional(readOnly = true)
    fun sendUserTempBanned(userTempBan: UserTempBan, delayedFrom: LocalDateTime? = null) {
        val textChannel = channelFor(ChannelBindingEvent.USER_BANNED) ?: return
        val values = playerValues(userTempBan.affectedUser) + staffValues(userTempBan.fromUser) + mapOf(
            "reason" to userTempBan.reason.orEmpty(),
            "until" to discordTime(userTempBan.endTimeStamp),
            "duration" to formatDuration(userTempBan.timeStamp, userTempBan.endTimeStamp),
            "delayed" to delayedNote(delayedFrom),
        )
        send(textChannel, DiscordMessageKind.PLAYER_TEMP_BANNED, values, profileButton(DiscordId.orNull(userTempBan.affectedUser?.discordIdLong)))
    }

    @Transactional(readOnly = true)
    fun sendUserWarned(userWarn: UserWarn) {
        val textChannel = channelFor(ChannelBindingEvent.USER_WARNED) ?: return
        val values = playerValues(userWarn.affectedUser) + staffValues(userWarn.fromUser) + ("reason" to userWarn.reason)
        send(textChannel, DiscordMessageKind.PLAYER_WARNED, values, profileButton(DiscordId.orNull(userWarn.affectedUser?.discordIdLong)))
    }

    /**
     * Discord timeout or ban in the sanction channel (panel, spam trap or directly in Discord). [details]
     * adds lines — the spam trap sends the message text in a code block so `@everyone` does not ping again.
     */
    fun sendDiscordSanction(sanction: UserDiscordSanction, details: String? = null) {
        val textChannel = channelFor(ChannelBindingEvent.DISCORD_SANCTION) ?: return
        val kind = when (sanction.type) {
            DiscordSanctionType.TIMEOUT -> DiscordMessageKind.DISCORD_TIMEOUT
            DiscordSanctionType.BAN -> DiscordMessageKind.DISCORD_BAN
        }
        val values = playerValues(sanction.affectedUser) + staffValues(sanction.fromUser) + mapOf(
            "reason" to sanction.reason.orEmpty(),
            "until" to sanction.endTimeStamp?.let(::discordTime).orEmpty(),
            "duration" to sanction.endTimeStamp?.let { formatDuration(sanction.timeStamp, it) }.orEmpty(),
            "source" to sanction.source.displayName,
            "details" to details.orEmpty(),
        )
        send(textChannel, kind, values, profileButton(DiscordId.orNull(sanction.affectedUser?.discordIdLong)))
    }

    /** Sanction channel: Discord timeout lifted or ban revoked. */
    fun sendDiscordSanctionRevoked(type: DiscordSanctionType, affectedUser: User, revokedBy: User, reason: String) {
        val textChannel = channelFor(ChannelBindingEvent.DISCORD_SANCTION) ?: return
        val sanction = when (type) {
            DiscordSanctionType.TIMEOUT -> bot.get("bot.tickets.notify.sanction.timeout")
            DiscordSanctionType.BAN -> bot.get("bot.tickets.notify.sanction.ban")
        }
        val values = playerValues(affectedUser) + staffValues(revokedBy) + mapOf("reason" to reason, "sanction" to sanction)
        send(textChannel, DiscordMessageKind.DISCORD_SANCTION_REVOKED, values, profileButton(DiscordId.orNull(affectedUser.discordIdLong)))
    }

    @Transactional(readOnly = true)
    fun sendUserObservationStarted(userObservationHistory: UserObservationHistory) {
        val analysis = userObservationHistory.analyzeObservation
        val event = if (analysis) ChannelBindingEvent.ANALYSIS_OBSERVATION_STARTED else ChannelBindingEvent.OBSERVATION_STARTED
        val textChannel = channelFor(event) ?: return
        val values = playerValues(userObservationHistory.affectedUser) + staffValues(userObservationHistory.fromUser) + mapOf(
            "reason" to userObservationHistory.reason,
            "ping" to discordBindingService.mention(if (analysis) RoleBindingPurpose.ANALYSIS_PING else RoleBindingPurpose.TEAM_PING),
        )
        send(textChannel, DiscordMessageKind.OBSERVATION_STARTED, values, profileButton(DiscordId.orNull(userObservationHistory.affectedUser.discordIdLong)))
    }

    fun sendVoiceChannelJoin(textChannel: TextChannel, member: Member, mentionRole: RoleBindingPurpose, channel: String, voiceChannelId: Long, voiceChannelJumpUrl: String) {
        sendVoiceChannelWaitMessage(textChannel, member, mentionRole, DiscordMessageKind.VOICE_SUPPORT_WAITING, mapOf("channel.name" to channel), voiceChannelId, voiceChannelJumpUrl)
    }

    /** Second ping when the member still waits after [waitedMinutes] — same buttons, own template. */
    fun sendVoiceChannelWaitReminder(textChannel: TextChannel, member: Member, mentionRole: RoleBindingPurpose, channel: String, voiceChannelId: Long, voiceChannelJumpUrl: String, waitedMinutes: Long) {
        sendVoiceChannelWaitMessage(
            textChannel, member, mentionRole, DiscordMessageKind.VOICE_SUPPORT_REMINDER,
            mapOf("channel.name" to channel, "minutes" to waitedMinutes.toString()), voiceChannelId, voiceChannelJumpUrl,
        )
    }

    private fun sendVoiceChannelWaitMessage(
        textChannel: TextChannel,
        member: Member,
        mentionRole: RoleBindingPurpose,
        kind: DiscordMessageKind,
        extraValues: Map<String, String>,
        voiceChannelId: Long,
        voiceChannelJumpUrl: String,
    ) {
        if (!discordGateway.sendsToDiscord()) return
        val buttons = buildList {
            add(Button.link(voiceChannelJumpUrl, bot.get("bot.tickets.notify.button.join")))
            add(Button.danger("move_into_channel-${member.idLong}-${voiceChannelId}", bot.get("bot.tickets.notify.button.move")))
            if (mainConfig.domain.isNotBlank()) {
                add(Button.link("${mainConfig.domain}/user/${member.idLong}/view", bot.get("bot.tickets.notify.button.user-in-panel")))
            }
            // Handled by VoiceSupportDocService (its prefix, format `<prefix><player>-<channel>`)
            add(Button.primary("${VoiceSupportDocService.PREFIX}${member.idLong}-${voiceChannelId}", bot.get("bot.tickets.notify.button.doc")))
        }
        val values = extraValues + mapOf(
            "ping" to discordBindingService.mention(mentionRole),
            "player.mention" to member.asMention,
            "player.id" to member.id,
            "player.name" to member.effectiveName,
            "player.avatar" to member.effectiveAvatarUrl,
            "player.joined" to DiscordTimestamps.full(member.timeJoined.toInstant()),
            "channel.mention" to "<#$voiceChannelId>",
        )
        send(textChannel, kind, values, listOf(Separator.createDivider(Separator.Spacing.SMALL), ActionRow.of(buttons)))
    }

    /**
     * Notice to a player as private thread in `SANCTION_USER_NOTIFY`. With an appeal category set (ticket
     * configuration) the button "Einspruch" is added (`ticket_appeal_<discordId>`, handled in
     * `TicketCommandService.showAppealModal`); without it there is none.
     *
     * @param kind one of the player notices (`NOTICE_*`); [values] fill its placeholders besides the player.
     * @return `false` when nothing was sent (instance does not send, channel or member missing)
     */
    fun sendSanctionInformationToUser(discordId: DiscordId, kind: DiscordMessageKind, values: Map<String, String>, withAppeal: Boolean = true): Boolean {
        val textChannel = channelFor(ChannelBindingEvent.SANCTION_USER_NOTIFY) ?: return false
        val member = guild?.getMemberById(discordId.value) ?: return false
        val buttons = buildList {
            add(Button.success("notifyRead", bot.get("bot.tickets.notify.button.read")))
            // Nothing to appeal against after an unban.
            if (withAppeal && ticketSystemConfigService.getConfig()?.appealCategoryId != null) {
                add(Button.secondary(TicketCommandModals.appealId(discordId), bot.get("bot.tickets.notify.button.appeal")))
            }
        }
        val playerValues = mapOf(
            "player.mention" to member.asMention,
            "player.id" to member.id,
            "player.name" to member.effectiveName,
        )
        val container = templates.container(
            kind, playerValues + values,
            listOf(Separator.createDivider(Separator.Spacing.SMALL), ActionRow.of(buttons)),
        )
        textChannel.createThreadChannel(bot.get("bot.tickets.notify.thread-name", member.effectiveName), true).queue { thread ->
            thread.addThreadMember(member).queue()
            thread.sendMessage("").useComponentsV2().setComponents(container).queue()
        }
        return true
    }

    /**
     * One summary post per mass unban (or its undo) in `USER_BANNED` instead of one message per ban
     * (a single wave once produced 72 posts).
     */
    fun sendMassRevokeSummary(actionId: Long, by: User?, reason: String, detections: String, players: Int, bans: Int, failed: Int, undone: Boolean = false) {
        val textChannel = channelFor(ChannelBindingEvent.USER_BANNED) ?: return
        val values = staffValues(by) + mapOf(
            "action.id" to actionId.toString(),
            "bans" to bans.toString(),
            "players" to players.toString(),
            "reason" to reason,
            "detections" to detections,
            "failed" to if (failed > 0) templates.value("mass-unban.failed", mapOf("count" to failed.toString())) else "",
        )
        val kind = if (undone) DiscordMessageKind.MASS_UNBAN_UNDONE else DiscordMessageKind.MASS_UNBAN
        send(textChannel, kind, values, panelButton("/bans/mass-unban/$actionId", bot.get("bot.tickets.notify.button.profile")))
    }

    fun sendDeployRequestNotification(request: DeployRequest) {
        val textChannel = channelFor(ChannelBindingEvent.DEPLOY_REQUEST) ?: return
        val values = mapOf(
            "author.name" to request.createdBy.user.username,
            "category" to "${request.category.emoji} ${request.category.displayName}",
            "category.emoji" to request.category.emoji,
            "change.type" to "${request.changeType.emoji} ${request.changeType.displayName}",
            "changelog.lines" to ChangelogLines.points(request.changelogMessage).joinToString("\n") { "- $it" },
        )
        val extras = mutableListOf<ContainerChildComponent>()
        val pathsText = request.filePaths.trim()
        if (pathsText.isNotBlank()) extras += dividedText(NotificationTexts.deployPaths(bot, pathsText))
        val noteText = request.devNote?.trim()
        if (!noteText.isNullOrBlank()) extras += dividedText(bot.get("bot.tickets.notify.note", noteText))
        extras += panelButton("/deploy", bot.get("bot.tickets.notify.button.deploy-list"))
        send(textChannel, DiscordMessageKind.DEPLOY_REQUEST, values, extras)
    }

    /** Maintenance mode switched on or off. */
    fun sendMaintenanceNotification(active: Boolean, webUser: WebUser?, message: String) {
        val textChannel = channelFor(ChannelBindingEvent.MAINTENANCE) ?: return
        val values = mapOf(
            "staff.name" to (webUser?.user?.username ?: "System"),
            "staff.mention" to (webUser?.user?.discordIdLong?.let { "<@$it>" } ?: "System"),
            "info" to message.take(NotificationTexts.MAINTENANCE_INFO_MAX),
        )
        send(textChannel, if (active) DiscordMessageKind.MAINTENANCE_ON else DiscordMessageKind.MAINTENANCE_OFF, values)
    }

    /** `1d 2h 5m` in the system language (templates). */
    private fun formatDuration(from: LocalDateTime, to: LocalDateTime): String =
        templates.durationShort(Duration.between(from, to).toMinutes())

    /** `{warn.type}` of [DiscordMessageKind.NOTICE_WARN] in the system language: „verwarnt“ / „verbal verwarnt“. */
    fun warnType(verbal: Boolean): String = templates.value(if (verbal) "warn.verbal" else "warn.normal")

    /**
     * Posts a faction announcement in the public faction channel. The text is written by the team, so
     * there is no template; the color comes from the kind of announcement.
     *
     * Deliberately **synchronous** (no `@Async`): the caller stores the returned message ID at the
     * announcement and so blocks a second publication.
     *
     * @return the Discord message ID, or `null` when the instance does not send, the channel is missing or sending failed.
     */
    fun sendFactionAnnouncement(announcement: FactionAnnouncement, text: String): Long? {
        val textChannel = channelFor(ChannelBindingEvent.FACTION_ANNOUNCEMENT) ?: return null
        val body = TextDisplay.of("$text\n-# <t:${Instant.now().epochSecond}:f>")
        val color = Color(announcement.kind.color.removePrefix("#").toInt(16))
        return runCatching {
            textChannel.sendMessage("")
                .useComponentsV2()
                .setComponents(Container.of(body).withAccentColor(color))
                .complete()
                .idLong
        }.getOrNull()
    }

    /**
     * Deletes a published faction announcement again. Synchronous, because the caller has to know whether
     * it worked; a message already deleted by hand yields `false`.
     */
    fun deleteFactionAnnouncement(messageIdLong: Long): Boolean {
        val textChannel = channelFor(ChannelBindingEvent.FACTION_ANNOUNCEMENT) ?: return false
        return runCatching {
            textChannel.deleteMessageById(messageIdLong).complete()
            true
        }.getOrDefault(false)
    }
}
