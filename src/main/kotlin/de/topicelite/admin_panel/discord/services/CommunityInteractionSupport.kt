package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.utils.MarkdownSanitizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Gemeinsames der Community-Klicks ([VerificationInteractions], [RolePanelInteractions]):
 * Antworten, Cooldown, Rollen auflösen und die Einträge in den Discord-Logs.
 */
internal class CommunityInteractionSupport(
    private val roleCheckService: DiscordRoleCheckService,
    private val discordLogService: DiscordLogService,
    private val bot: BotTexts,
) {
    private val logger = logger()

    /** Merkt je Nutzer den letzten Klick; `true` = zu schnell nach dem letzten. */
    class Cooldown(private val cooldownMs: Long) {
        private val lastClick = ConcurrentHashMap<DiscordId, Long>()

        fun hit(userId: DiscordId): Boolean {
            val now = System.currentTimeMillis()
            val last = lastClick[userId]
            if (last != null && now - last < cooldownMs) return true
            lastClick[userId] = now
            if (lastClick.size > CLEANUP_SIZE) lastClick.entries.removeIf { now - it.value > cooldownMs }
            return false
        }

        private companion object {
            const val CLEANUP_SIZE = 500
        }
    }

    fun answer(hook: InteractionHook, text: String) {
        hook.editOriginal(text.trim().take(MAX_REPLY).ifBlank { bot.get("bot.community.done") }).queue(null) { error ->
            logger.debug("Reply to community interaction not deliverable: {}", error.message)
        }
    }

    fun canAssign(role: Role): Boolean = roleCheckService.canAssign(role)

    /** Löst Rollen-IDs auf; fehlende oder nicht vergebbare Rollen landen als Problemtext in `second`. */
    fun resolveRoles(guild: Guild, roleIds: List<Long>): Pair<List<Role>, List<String>> {
        val roles = mutableListOf<Role>()
        val problems = mutableListOf<String>()
        roleIds.forEach { id ->
            val role = guild.getRoleById(id)
            when {
                role == null -> problems.add(roleMissingText(id))
                !canAssign(role) -> problems.add(roleNotAssignableText(id))
                else -> roles.add(role)
            }
        }
        return roles to problems
    }

    fun logChange(
        type: DiscordLogEventType,
        title: String,
        member: Member,
        added: List<Role>,
        removed: List<Role>,
        panelName: String?,
        extra: String?,
    ) {
        val lines = buildList {
            add(memberLine(member))
            if (panelName != null) add(bot.get("bot.community.log.panel", MarkdownSanitizer.escape(panelName)))
            if (added.isNotEmpty()) add(bot.get("bot.community.log.added", added.joinToString(", ") { "<@&${it.idLong}>" }))
            if (removed.isNotEmpty()) add(bot.get("bot.community.log.removed", removed.joinToString(", ") { "<@&${it.idLong}>" }))
            if (extra != null) add(extra)
        }
        try {
            discordLogService.log(
                DiscordLogEntry(
                    type = type,
                    title = title,
                    lines = lines,
                    targetUserId = member.idLong,
                    actorId = member.idLong,
                    thumbnailUrl = member.effectiveAvatarUrl,
                    panelPath = "/user/${member.idLong}/view",
                )
            )
        } catch (e: Exception) {
            logger.warn("{} log failed: {}", type, e.message)
        }
    }

    fun logError(title: String, lines: List<String>, userId: DiscordId?, panelPath: String, channelId: Long? = null) {
        logger.warn("Discord-Community: {} – {}", title, lines.joinToString(" | "))
        try {
            discordLogService.log(
                DiscordLogEntry(
                    type = DiscordLogEventType.COMMUNITY_ERROR,
                    title = title,
                    lines = lines,
                    targetUserId = userId?.value,
                    channelId = channelId,
                    panelPath = panelPath,
                )
            )
        } catch (e: Exception) {
            logger.warn("COMMUNITY_ERROR could not be logged: {}", e.message)
        }
    }

    fun cooldownText() = bot.get("bot.community.cooldown")
    fun guildOnlyText() = bot.get("bot.community.guild-only")
    fun roleFailedText() = bot.get("bot.community.role-failed")
    fun genericErrorText() = bot.get("bot.community.generic-error")

    fun roleMissingText(roleId: Long) = bot.get("bot.community.log.role-missing", roleId.toString())
    fun roleNotAssignableText(roleId: Long) = bot.get("bot.community.log.role-not-assignable", roleId.toString())
    fun triggeredBy(member: Member) = bot.get("bot.community.log.triggered-by", member.idLong.toString())
    fun memberLine(member: Member) = bot.get("bot.community.log.member", member.idLong.toString())
    fun panelLine(panelName: String) = bot.get("bot.community.log.panel-name", panelName)

    companion object {
        const val MAX_REPLY = 2000
    }
}
