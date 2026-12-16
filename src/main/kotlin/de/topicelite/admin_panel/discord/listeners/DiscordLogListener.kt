package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.DiscordCachedMessage
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.services.DiscordInviteTracker
import de.topicelite.admin_panel.discord.services.DiscordLogConfigService
import de.topicelite.admin_panel.discord.services.DiscordLogEntry
import de.topicelite.admin_panel.discord.services.DiscordLogFormatter
import de.topicelite.admin_panel.discord.services.DiscordLogService
import de.topicelite.admin_panel.discord.services.DiscordLogSnapshot
import de.topicelite.admin_panel.discord.services.DiscordMessageCacheService
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.User
import net.dv8tion.jda.api.events.automod.AutoModExecutionEvent
import net.dv8tion.jda.api.events.guild.invite.GuildInviteCreateEvent
import net.dv8tion.jda.api.events.guild.invite.GuildInviteDeleteEvent
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateAvatarEvent
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateBoostTimeEvent
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateNicknameEvent
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdatePendingEvent
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceGuildDeafenEvent
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceGuildMuteEvent
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent
import net.dv8tion.jda.api.events.message.MessageBulkDeleteEvent
import net.dv8tion.jda.api.events.message.MessageDeleteEvent
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.events.message.MessageUpdateEvent
import net.dv8tion.jda.api.events.user.update.UserUpdateAvatarEvent
import net.dv8tion.jda.api.events.user.update.UserUpdateGlobalNameEvent
import net.dv8tion.jda.api.events.user.update.UserUpdateNameEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Component

/**
 * Discord-Logs aus Gateway-Events: Nachrichten, Mitglieder-Änderungen, Sprachkanäle, Einladungen,
 * AutoMod. Beitritt/Verlassen kommen nicht von hier, sondern über den `MembershipListener`.
 *
 * Reihenfolge je Handler: billige Typ-/Server-Prüfung → „sendet an Discord“ → Snapshot-Ziel vorhanden?
 * Danach wird nur formatiert und eingereiht; Cache-Abfragen laufen als Future auf dem Thread
 * `discord-log-cache`. **Kein** DB-Zugriff, **kein** `complete()` auf dem JDA-Event-Thread.
 */
@BelongsToModule("discord-logs")
@Component
class DiscordLogListener(
    private val configService: DiscordLogConfigService,
    private val logService: DiscordLogService,
    private val cacheService: DiscordMessageCacheService,
    private val inviteTracker: DiscordInviteTracker,
    private val deleteActorResolver: DiscordDeleteActorResolver,
    private val discordGateway: DiscordGateway,
    private val bot: BotTexts,
) : ListenerAdapter() {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    /** Snapshot, sofern die Instanz sendet und das Ereignis ein Ziel hat — sonst `null` (= nichts tun). */
    private fun active(type: DiscordLogEventType): DiscordLogSnapshot? {
        if (!discordGateway.sendsToDiscord()) return null
        val snap = configService.snapshot()
        return if (snap.target(type) != null) snap else null
    }

    private fun ours(g: Guild): Boolean = g.idLong == guild.idLong

    private fun skipBot(user: User, snap: DiscordLogSnapshot): Boolean = user.isBot && snap.ignoreBots

    private fun hasIgnoredRole(member: Member?, snap: DiscordLogSnapshot): Boolean =
        member != null && snap.ignoredRoleIds.isNotEmpty() && member.roles.any { it.idLong in snap.ignoredRoleIds }

    override fun onMessageReceived(event: MessageReceivedEvent) {
        if (!event.isFromGuild || !discordGateway.sendsToDiscord()) return
        cacheService.onMessage(event.message)
    }

    override fun onMessageUpdate(event: MessageUpdateEvent) {
        if (!event.isFromGuild || !ours(event.guild)) return
        if (!discordGateway.sendsToDiscord()) return
        val message = event.message
        // Ohne Bearbeitungszeit ist es kein Edit, sondern z. B. ein nachgeladenes Link-Embed.
        if (message.timeEdited == null || message.isWebhookMessage) return
        val snap = configService.snapshot()
        if (!snap.enabled) return
        if (skipBot(event.author, snap) || hasIgnoredRole(event.member, snap)) return
        if (logService.isIgnoredChannel(event.channel.idLong, snap)) return

        val messageId = message.idLong
        val newContent = message.contentRaw
        if (snap.target(DiscordLogEventType.MESSAGE_EDIT) != null) {
            logEditAfterLookup(messageId, newContent, event.author, event.channel.idLong, message.jumpUrl)
        }
        // Nach dem Lookup eingereiht (gleicher Thread, FIFO) — der Lookup sieht noch den alten Text.
        cacheService.onEdit(messageId, newContent)
    }

    private fun logEditAfterLookup(messageId: Long, newContent: String, author: User, channelId: Long, jumpUrl: String) {
        cacheService.lookup(messageId).thenAccept { old ->
            try {
                if (old != null && old.content == newContent) return@thenAccept
                logService.log(
                    DiscordLogEntry(
                        type = DiscordLogEventType.MESSAGE_EDIT,
                        title = DiscordLogEventType.MESSAGE_EDIT.title(bot),
                        lines = listOf(
                            "**" + bot.get("bot.logs.field.author") + ":** " + DiscordLogFormatter.userLine(author.idLong, author.name),
                            "**" + bot.get("bot.logs.field.channel") + ":** <#$channelId> · [" + bot.get("bot.logs.value.jump-to-message") + "]($jumpUrl)",
                            "**" + bot.get("bot.logs.field.before") + ":** \n" + (old?.let { DiscordLogFormatter.quote(bot, it.content) } ?: bot.get("bot.logs.value.not-cached")),
                            "**" + bot.get("bot.logs.field.after") + ":** \n" + DiscordLogFormatter.quote(bot, newContent),
                        ),
                        targetUserId = author.idLong,
                        actorId = author.idLong,
                        channelId = channelId,
                    ),
                )
            } catch (e: Exception) {
                logger.warn("Edit log {} failed: {}", messageId, e.message)
            }
        }
    }

    override fun onMessageDelete(event: MessageDeleteEvent) {
        if (!event.isFromGuild || !ours(event.guild)) return
        val snap = active(DiscordLogEventType.MESSAGE_DELETE) ?: return
        val channelId = event.channel.idLong
        if (logService.isIgnoredChannel(channelId, snap)) return
        val messageId = event.messageIdLong

        cacheService.lookup(messageId).thenAccept { cached ->
            try {
                if (cached == null) {
                    logService.log(
                        DiscordLogEntry(
                            type = DiscordLogEventType.MESSAGE_DELETE,
                            title = DiscordLogEventType.MESSAGE_DELETE.title(bot),
                            lines = listOf(bot.get("bot.logs.message.deleted-unknown", messageId.toString(), channelId.toString())),
                            channelId = channelId,
                        ),
                    )
                    return@thenAccept
                }
                logDeleted(cached, channelId, snap.resolveDeleteActor)
            } catch (e: Exception) {
                logger.warn("Delete log {} failed: {}", messageId, e.message)
            }
        }
    }

    private fun logDeleted(cached: DiscordCachedMessage, channelId: Long, resolveActor: Boolean) {
        val lines = GatewayLogLines.deletedMessageLines(bot, cached, channelId)
        val post: (Long?) -> Unit = { deleter ->
            logService.log(
                DiscordLogEntry(
                    type = DiscordLogEventType.MESSAGE_DELETE,
                    title = DiscordLogEventType.MESSAGE_DELETE.title(bot),
                    lines = lines + GatewayLogLines.deleterLine(bot, deleter, cached.authorId),
                    targetUserId = cached.authorId,
                    actorId = deleter,
                    channelId = channelId,
                ),
            )
        }
        if (resolveActor) deleteActorResolver.request(cached.authorId, channelId, post) else post(null)
    }

    override fun onMessageBulkDelete(event: MessageBulkDeleteEvent) {
        if (!ours(event.guild)) return
        val snap = active(DiscordLogEventType.MESSAGE_BULK_DELETE) ?: return
        val channelId = event.channel.idLong
        if (logService.isIgnoredChannel(channelId, snap)) return
        val ids = event.messageIds.mapNotNull { it.toLongOrNull() }

        cacheService.lookupAll(ids).thenAccept { cached ->
            try {
                val lines = GatewayLogLines.bulkDeleteLines(bot, channelId, ids.size, cached)
                deleteActorResolver.resolveBulk(channelId) { actor ->
                    logService.log(
                        DiscordLogEntry(
                            type = DiscordLogEventType.MESSAGE_BULK_DELETE,
                            title = DiscordLogEventType.MESSAGE_BULK_DELETE.title(bot),
                            lines = lines,
                            actorId = actor,
                            channelId = channelId,
                        ),
                    )
                }
            } catch (e: Exception) {
                logger.warn("Bulk delete log failed: {}", e.message)
            }
        }
    }

    override fun onGuildMemberUpdateNickname(event: GuildMemberUpdateNicknameEvent) {
        if (!ours(event.guild)) return
        val snap = active(DiscordLogEventType.MEMBER_NICKNAME) ?: return
        val user = event.user
        if (skipBot(user, snap)) return
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.MEMBER_NICKNAME,
                title = DiscordLogEventType.MEMBER_NICKNAME.title(bot),
                lines = listOf(
                    DiscordLogFormatter.userLine(user.idLong, user.name),
                ) + GatewayLogLines.beforeAfter(bot, event.oldNickname, event.newNickname, bot.get("bot.logs.value.no-nickname")),
                targetUserId = user.idLong,
                thumbnailUrl = event.member.effectiveAvatarUrl,
                panelPath = "/user/${user.idLong}/view",
            ),
        )
    }

    override fun onUserUpdateName(event: UserUpdateNameEvent) {
        logNameChange(event.user, bot.get("bot.logs.title.username"), event.oldName, event.newName)
    }

    override fun onUserUpdateGlobalName(event: UserUpdateGlobalNameEvent) {
        logNameChange(event.user, bot.get("bot.logs.title.display-name"), event.oldGlobalName, event.newGlobalName)
    }

    private fun logNameChange(user: User, title: String, old: String?, new: String?) {
        val snap = active(DiscordLogEventType.MEMBER_NAME) ?: return
        if (skipBot(user, snap) || !guild.isMember(user)) return
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.MEMBER_NAME,
                title = title,
                lines = listOf(
                    "<@${user.idLong}> · ${DiscordLogFormatter.code(user.idLong.toString())}",
                ) + GatewayLogLines.beforeAfter(bot, old, new, "—"),
                targetUserId = user.idLong,
                actorId = user.idLong,
                thumbnailUrl = user.effectiveAvatarUrl,
                panelPath = "/user/${user.idLong}/view",
            ),
        )
    }

    override fun onUserUpdateAvatar(event: UserUpdateAvatarEvent) {
        val snap = active(DiscordLogEventType.MEMBER_AVATAR) ?: return
        val user = event.user
        if (skipBot(user, snap) || !guild.isMember(user)) return
        logAvatar(user, bot.get("bot.logs.title.avatar"), event.oldAvatarUrl, event.newAvatarUrl ?: user.effectiveAvatarUrl)
    }

    override fun onGuildMemberUpdateAvatar(event: GuildMemberUpdateAvatarEvent) {
        if (!ours(event.guild)) return
        val snap = active(DiscordLogEventType.MEMBER_AVATAR) ?: return
        if (skipBot(event.user, snap)) return
        logAvatar(event.user, bot.get("bot.logs.title.server-avatar"), event.oldAvatarUrl, event.newAvatarUrl ?: event.member.effectiveAvatarUrl)
    }

    private fun logAvatar(user: User, title: String, oldUrl: String?, newUrl: String) {
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.MEMBER_AVATAR,
                title = title,
                lines = listOfNotNull(
                    DiscordLogFormatter.userLine(user.idLong, user.name),
                    oldUrl?.let { "**" + bot.get("bot.logs.field.before") + ":** [" + bot.get("bot.logs.value.image") + "]($it)" },
                    "**" + bot.get("bot.logs.field.after") + ":** [" + bot.get("bot.logs.value.image") + "]($newUrl)",
                ),
                targetUserId = user.idLong,
                actorId = user.idLong,
                thumbnailUrl = newUrl,
                panelPath = "/user/${user.idLong}/view",
            ),
        )
    }

    override fun onGuildMemberUpdateBoostTime(event: GuildMemberUpdateBoostTimeEvent) {
        if (!ours(event.guild)) return
        active(DiscordLogEventType.MEMBER_BOOST) ?: return
        val user = event.user
        val started = event.newTimeBoosted != null
        if (started == (event.oldTimeBoosted != null)) return
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.MEMBER_BOOST,
                title = bot.get(if (started) "bot.logs.title.boost-started" else "bot.logs.title.boost-ended"),
                lines = listOf(
                    DiscordLogFormatter.userLine(user.idLong, user.name),
                    "**" + bot.get("bot.logs.field.server-boosts") + ":** ${event.guild.boostCount}",
                ),
                targetUserId = user.idLong,
                actorId = user.idLong,
                thumbnailUrl = event.member.effectiveAvatarUrl,
                panelPath = "/user/${user.idLong}/view",
            ),
        )
    }

    override fun onGuildMemberUpdatePending(event: GuildMemberUpdatePendingEvent) {
        if (event.newPending || !ours(event.guild)) return
        val snap = active(DiscordLogEventType.MEMBER_SCREENING) ?: return
        val user = event.user
        if (skipBot(user, snap)) return
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.MEMBER_SCREENING,
                title = DiscordLogEventType.MEMBER_SCREENING.title(bot),
                lines = listOf(DiscordLogFormatter.userLine(user.idLong, user.name)),
                targetUserId = user.idLong,
                actorId = user.idLong,
                panelPath = "/user/${user.idLong}/view",
            ),
        )
    }

    override fun onGuildVoiceUpdate(event: GuildVoiceUpdateEvent) {
        if (!ours(event.guild) || !discordGateway.sendsToDiscord()) return
        val joined = event.channelJoined
        val left = event.channelLeft
        val type = when {
            joined != null && left != null -> DiscordLogEventType.VOICE_MOVE
            joined != null -> DiscordLogEventType.VOICE_JOIN
            left != null -> DiscordLogEventType.VOICE_LEAVE
            else -> return
        }
        val snap = active(type) ?: return
        val user = event.member.user
        if (skipBot(user, snap)) return
        val (title, channelLine) = when (type) {
            DiscordLogEventType.VOICE_MOVE -> type.title(bot) to
                "**" + bot.get("bot.logs.field.from") + ":** <#${left!!.idLong}> → **" + bot.get("bot.logs.field.to") + ":** <#${joined!!.idLong}>"
            DiscordLogEventType.VOICE_JOIN -> type.title(bot) to "**" + bot.get("bot.logs.field.channel") + ":** <#${joined!!.idLong}>"
            else -> type.title(bot) to "**" + bot.get("bot.logs.field.channel") + ":** <#${left!!.idLong}>"
        }
        logService.log(
            DiscordLogEntry(
                type = type,
                title = title,
                lines = listOf(DiscordLogFormatter.userLine(user.idLong, user.name), channelLine),
                targetUserId = user.idLong,
                actorId = if (type == DiscordLogEventType.VOICE_MOVE) null else user.idLong,
                channelId = (joined ?: left)?.idLong,
            ),
        )
    }

    override fun onGuildVoiceGuildMute(event: GuildVoiceGuildMuteEvent) {
        if (!ours(event.guild)) return
        logVoiceMod(event.member, bot.get(if (event.isGuildMuted) "bot.logs.title.server-muted" else "bot.logs.title.server-unmuted"))
    }

    override fun onGuildVoiceGuildDeafen(event: GuildVoiceGuildDeafenEvent) {
        if (!ours(event.guild)) return
        logVoiceMod(event.member, bot.get(if (event.isGuildDeafened) "bot.logs.title.server-deafened" else "bot.logs.title.server-undeafened"))
    }

    private fun logVoiceMod(member: Member, title: String) {
        val snap = active(DiscordLogEventType.VOICE_MOD) ?: return
        if (skipBot(member.user, snap)) return
        val channel = member.voiceState?.channel
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.VOICE_MOD,
                title = title,
                lines = listOfNotNull(
                    DiscordLogFormatter.userLine(member.idLong, member.user.name),
                    channel?.let { "**" + bot.get("bot.logs.field.channel") + ":** <#${it.idLong}>" },
                ),
                targetUserId = member.idLong,
                channelId = channel?.idLong,
            ),
        )
    }

    override fun onGuildInviteCreate(event: GuildInviteCreateEvent) {
        if (!ours(event.guild) || !discordGateway.sendsToDiscord()) return
        val invite = event.invite
        inviteTracker.onInviteCreated(invite)
        active(DiscordLogEventType.INVITE_CREATE) ?: return
        val inviter = invite.inviter
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.INVITE_CREATE,
                title = DiscordLogEventType.INVITE_CREATE.title(bot),
                lines = GatewayLogLines.inviteLines(bot, invite, event.channel.idLong),
                targetUserId = inviter?.idLong,
                actorId = inviter?.idLong,
                channelId = event.channel.idLong,
            ),
        )
    }

    override fun onGuildInviteDelete(event: GuildInviteDeleteEvent) {
        if (!ours(event.guild) || !discordGateway.sendsToDiscord()) return
        inviteTracker.onInviteDeleted(event.code)
        active(DiscordLogEventType.INVITE_DELETE) ?: return
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.INVITE_DELETE,
                title = DiscordLogEventType.INVITE_DELETE.title(bot),
                lines = listOf(
                    "**" + bot.get("bot.logs.field.code") + ":** ${DiscordLogFormatter.code(event.code)}",
                    "**" + bot.get("bot.logs.field.channel") + ":** <#${event.channel.idLong}>",
                ),
                channelId = event.channel.idLong,
            ),
        )
    }

    override fun onAutoModExecution(event: AutoModExecutionEvent) {
        if (!ours(event.guild)) return
        active(DiscordLogEventType.AUTOMOD_ACTION) ?: return
        val userId = event.userIdLong
        val channel = event.channel
        val action = GatewayLogLines.autoModAction(bot, event.response)
        val content = event.content
        logService.log(
            DiscordLogEntry(
                type = DiscordLogEventType.AUTOMOD_ACTION,
                title = bot.get("bot.logs.title.automod", action),
                lines = listOfNotNull(
                    "**" + bot.get("bot.logs.field.member") + ":** " + DiscordLogFormatter.userLine(userId, guild.getMemberById(userId)?.user?.name),
                    channel?.let { "**" + bot.get("bot.logs.field.channel") + ":** <#${it.idLong}>" },
                    "**" + bot.get("bot.logs.field.rule") + ":** ${DiscordLogFormatter.code(event.ruleIdLong.toString())} · ${event.triggerType.name}",
                    event.matchedKeyword?.let { "**" + bot.get("bot.logs.field.match") + ":** ${DiscordLogFormatter.code(it)}" },
                    if (content.isNotBlank()) "**" + bot.get("bot.logs.field.content") + ":** \n" + DiscordLogFormatter.quote(bot, content) else null,
                ),
                targetUserId = userId,
                channelId = channel?.idLong,
                panelPath = "/user/$userId/view",
            ),
        )
    }
}
