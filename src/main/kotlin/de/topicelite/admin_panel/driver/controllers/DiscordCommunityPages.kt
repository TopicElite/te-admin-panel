package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.DiscordMessageDesign
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.enums.DiscordJoinTrigger
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.ChannelPurpose
import de.topicelite.admin_panel.discord.services.DiscordCommunityMessageBuilder
import de.topicelite.admin_panel.discord.services.DiscordCommunityPublisher
import de.topicelite.admin_panel.discord.services.DiscordGuildOptionsService
import de.topicelite.admin_panel.discord.services.DiscordOption
import de.topicelite.admin_panel.discord.services.DiscordPlaceholderService
import de.topicelite.admin_panel.discord.services.DiscordRoleCheckService
import de.topicelite.admin_panel.discord.services.DiscordRoleOption
import de.topicelite.admin_panel.discord.services.IssueLevel
import de.topicelite.admin_panel.discord.services.PanelMessageStatus
import de.topicelite.admin_panel.discord.services.PanelPublishResult
import de.topicelite.admin_panel.discord.services.RoleIssue
import de.topicelite.admin_panel.discord.services.RolePurpose
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import net.dv8tion.jda.api.entities.Guild
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Component
import org.springframework.ui.Model
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * What the three Discord community pages (welcome, verification, role panels) share: the access check,
 * the common model attributes, select lists, role and channel checks and the flash messages after
 * publishing. Every Discord read is caught, so a page renders without a bot connection.
 */
@Component
class DiscordCommunityPages(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val discordGateway: DiscordGateway,
    private val guildOptionsService: DiscordGuildOptionsService,
    private val roleCheckService: DiscordRoleCheckService,
    private val publisher: DiscordCommunityPublisher,
    private val messageBuilder: DiscordCommunityMessageBuilder,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(DiscordCommunityController::class.java)

    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    val guild: Guild get() = discordGateway.requireGuild()

    fun sendsToDiscord(): Boolean = discordGateway.sendsToDiscord()

    /** The signed-in user if they may manage the community, else `null`. */
    fun manager(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication)
            .takeIf { it.administrator || it.permissions.canManageDiscordCommunity }

    /** Tabs, sending switch, bot rights and the sample values of the preview. */
    fun addCommon(model: Model, webUser: WebUser, activeTab: String) {
        model.addAttribute("webUser", webUser)
        model.addAttribute("sendsToDiscord", discordGateway.sendsToDiscord())
        model.addAttribute("activeTab", activeTab)
        model.addAttribute(
            "botIssues",
            (safe("Bot-Rechte") { roleCheckService.botIssues(false, false) }
                ?: listOf(UiMessage("discord-admin.bot-issue.unchecked"))).map { messages.get(it) },
        )
        model.addAttribute("placeholders", DiscordPlaceholderService.PLACEHOLDERS)
        model.addAttribute("customEmojis", safe("Emojis") { guildOptionsService.customEmojis() } ?: emptyList<Any>())
        model.addAttribute("roleNames", safe("Rollennamen") { guildOptionsService.roleNames() } ?: emptyMap<Long, String>())
        model.addAttribute("channelNames", safe("Kanalnamen") { guildOptionsService.channelNames() } ?: emptyMap<Long, String>())
        addPreviewSamples(model, webUser)
    }

    /** The signed-in user stands in for the "new member" of the preview. */
    private fun addPreviewSamples(model: Model, webUser: WebUser) {
        val name = webUser.user.username.ifBlank { messages.get("discord-admin.preview.new-member") }
        model.addAttribute("sampleUser", name)
        model.addAttribute("sampleName", name)
        model.addAttribute("sampleAvatar", webUser.discordAvatarUrl)
        model.addAttribute("serverName", safe("Servername") { guild.name } ?: messages.get("discord-admin.preview.server"))
        model.addAttribute("memberCount", safe("Mitgliederzahl") { guild.memberCount } ?: 0)
        model.addAttribute("botName", safe("Bot-Name") { guild.selfMember.effectiveName } ?: "Bot")
        model.addAttribute("botAvatar", safe("Bot-Avatar") { guild.selfMember.effectiveAvatarUrl } ?: "")
    }

    fun textChannels(): List<DiscordOption> =
        safe("Textkanäle") { guildOptionsService.textChannels() } ?: emptyList()

    fun roles(): List<DiscordRoleOption> =
        safe("Rollen") { guildOptionsService.roles() } ?: emptyList()

    /** Channel select; a stored channel that was deleted in Discord stays as an entry. */
    fun channelSelect(channels: List<DiscordOption>, selectedId: Long): List<ChannelSelectOption> {
        val list = channels.map { ChannelSelectOption(it.id, it.label, it.id == selectedId) }.toMutableList()
        if (selectedId != 0L && channels.none { it.id == selectedId }) {
            list.add(0, ChannelSelectOption(selectedId, messages.get("discord-admin.unknown-channel", selectedId.toString()), true))
        }
        return list
    }

    /**
     * Role multi-select. For roles the bot has to hand out ([requireAssignable]) the ones it cannot assign are
     * locked and carry the reason, unless they are already selected: the browser does not send a disabled
     * `<option>`, saving would silently drop it. Stored roles deleted in Discord stay for the same reason.
     */
    fun roleSelect(
        roles: List<DiscordRoleOption>,
        selectedIds: Collection<Long>,
        requireAssignable: Boolean,
    ): List<RoleSelectOption> {
        val selected = selectedIds.toSet()
        val list = roles.map { r ->
            val isSelected = r.id in selected
            val problem = requireAssignable && !r.assignable
            val label = if (problem && r.hint != null) "${r.name} — ${messages.get(r.hint)}" else r.name
            RoleSelectOption(r.id, label, r.colorHex, isSelected, problem && !isSelected)
        }.toMutableList()
        selected.filter { id -> roles.none { it.id == id } }.forEach { id ->
            list.add(0, RoleSelectOption(id, messages.get("discord-admin.unknown-role", id.toString()), null, true, false))
        }
        return list
    }

    fun roleIssues(setLabel: UiMessage, ids: Collection<Long>, purpose: RolePurpose): List<IssueView> {
        if (ids.isEmpty()) return emptyList()
        val issues = safe("Rollenprüfung") { roleCheckService.checkRoles(ids, purpose) }
            ?: return listOf(IssueView("warn", messages.get("discord-admin.issue.roles-unchecked", setLabel)))
        return issues.map { IssueView(levelOf(it), messages.get("discord-admin.issue.role", setLabel, it.roleName, it.message)) }
    }

    fun channelIssues(label: UiMessage, channelId: Long, purpose: ChannelPurpose): List<IssueView> {
        if (channelId == 0L) return emptyList()
        val issues = safe("Kanalprüfung") { roleCheckService.checkChannel(channelId, purpose) }
            ?: return listOf(IssueView("warn", messages.get("discord-admin.issue.channel-unchecked", label)))
        return issues.map { IssueView("bad", messages.get("discord-admin.issue.channel", label, it)) }
    }

    fun warnIssue(key: String) = IssueView("warn", messages.get(key))

    private fun levelOf(issue: RoleIssue) = if (issue.level == IssueLevel.WARNING) "warn" else "bad"

    /**
     * Checks the roles of a form before saving. A failed check is noted in [errors] ([uncheckedKey]);
     * blocking problems of [setLabel] go there too. The rest is returned for [warningSuffix].
     */
    fun checkRoles(
        logLabel: String,
        setLabel: UiMessage,
        errors: MutableList<UiMessage>,
        uncheckedKey: String = "discord-admin.error.roles-unchecked",
        check: (DiscordRoleCheckService) -> List<RoleIssue>,
    ): List<RoleIssue> {
        val issues = try {
            check(roleCheckService)
        } catch (e: Exception) {
            logger.warn("Role check ({}) failed: {}", logLabel, e.message)
            errors += UiMessage(uncheckedKey)
            return emptyList()
        }
        if (roleCheckService.hasBlocking(issues)) errors += blockingText(setLabel, issues)
        return issues
    }

    private fun roleIssueText(issue: RoleIssue) = UiMessage("discord-admin.issue.role-short", issue.roleName, issue.message)

    private fun blockingText(setLabel: UiMessage, issues: List<RoleIssue>): UiMessage =
        UiMessage("discord-admin.issue.blocking", setLabel, issues.filter { it.level == IssueLevel.BLOCKED }.map(::roleIssueText))

    /** Non-blocking problems are appended to the success message. */
    fun warningSuffix(issues: List<RoleIssue>): String {
        val rest = issues.filter { it.level != IssueLevel.BLOCKED }
        if (rest.isEmpty()) return ""
        return " " + messages.get("discord-admin.issue.warning-suffix", rest.map(::roleIssueText))
    }

    fun validate(design: DiscordMessageDesign, buttonCount: Int): List<UiMessage> = try {
        messageBuilder.validate(design, buttonCount)
    } catch (e: Exception) {
        logger.warn("Design check failed: {}", e.message)
        listOf(UiMessage("discord-admin.design.error.unchecked", e.message ?: ""))
    }

    fun parseTrigger(value: String, errors: MutableList<UiMessage>): DiscordJoinTrigger? {
        val parsed = DiscordJoinTrigger.entries.firstOrNull { it.name == value }
        if (parsed == null) errors += UiMessage("discord-admin.error.unknown-trigger", value)
        return parsed
    }

    fun parseStyle(value: String, errors: MutableList<UiMessage>): DiscordButtonStyle? {
        val parsed = DiscordButtonStyle.entries.firstOrNull { it.name == value }
        if (parsed == null) errors += UiMessage("discord-admin.error.unknown-style", value)
        return parsed
    }

    fun status(channelId: Long, messageId: Long): StatusView {
        if (messageId == 0L) return StatusView("NOT_POSTED", messages.get("discord-admin.status.not-posted"), "muted")
        val status = safe("Nachrichtenstatus") { publisher.messageStatus(channelId, messageId) }
            ?: PanelMessageStatus.UNKNOWN
        return when (status) {
            PanelMessageStatus.OK -> StatusView("OK", messages.get("discord-admin.status.ok"), "ok")
            PanelMessageStatus.MISSING -> StatusView("MISSING", messages.get("discord-admin.status.missing"), "bad")
            PanelMessageStatus.CHANNEL_MISSING -> StatusView("CHANNEL_MISSING", messages.get("discord-admin.status.channel-missing"), "bad")
            PanelMessageStatus.NOT_POSTED -> StatusView("NOT_POSTED", messages.get("discord-admin.status.not-posted"), "muted")
            PanelMessageStatus.UNKNOWN -> StatusView(
                "UNKNOWN",
                messages.get(if (discordGateway.sendsToDiscord()) "discord-admin.status.unknown" else "discord-admin.status.unknown-elsewhere"),
                "muted",
            )
        }
    }

    fun messageUrl(channelId: Long, messageId: Long): String? {
        if (messageId == 0L || channelId == 0L) return null
        return safe("Nachrichten-Link") { publisher.messageUrl(channelId, messageId) }
    }

    /** Result of an update after saving as (ok, text). */
    fun describe(result: PanelPublishResult): Pair<Boolean, String> = when (result) {
        is PanelPublishResult.Posted -> true to messages.get("discord-admin.sync.posted")
        is PanelPublishResult.Updated -> true to messages.get("discord-admin.sync.updated")
        is PanelPublishResult.Failed -> false to messages.get("discord-admin.sync.failed", result.reason)
    }

    fun flashPublish(
        redirectAttributes: RedirectAttributes,
        what: UiMessage,
        action: () -> PanelPublishResult,
    ) {
        try {
            when (val result = action()) {
                is PanelPublishResult.Posted ->
                    redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.publish.posted", what))
                is PanelPublishResult.Updated ->
                    redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.publish.updated", what))
                is PanelPublishResult.Failed ->
                    redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.publish.failed", result.reason))
            }
        } catch (e: Exception) {
            logger.error("Sending {} failed", what.key, e)
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.send", e.message ?: ""))
        }
    }

    /** Flashes "not saved" with all [errors]; `true` if there were any. */
    fun rejected(redirectAttributes: RedirectAttributes, key: String, errors: List<UiMessage>): Boolean {
        if (errors.isEmpty()) return false
        redirectAttributes.addFlashAttribute("error", messages.get(key, errors))
        return true
    }

    fun flashException(redirectAttributes: RedirectAttributes, e: Exception, key: String = "discord-admin.error.save") {
        redirectAttributes.addFlashAttribute("error", messages.get(key, e.message ?: ""))
    }

    fun <T> safe(what: String, block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        logger.warn("Discord data ({}) not available: {}", what, e.message)
        null
    }

    companion object {

        /** The channel a panel message was posted to; before the first post it is the configured one. */
        fun postedChannel(messageChannelId: Long, channelId: Long): Long =
            if (messageChannelId != 0L) messageChannelId else channelId
    }
}
