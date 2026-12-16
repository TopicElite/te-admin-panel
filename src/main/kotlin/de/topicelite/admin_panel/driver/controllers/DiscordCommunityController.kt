package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.DiscordWelcomeConfig
import de.topicelite.admin_panel.discord.enums.DiscordJoinTrigger
import de.topicelite.admin_panel.discord.services.ChannelPurpose
import de.topicelite.admin_panel.discord.services.DiscordWelcomeConfigService
import de.topicelite.admin_panel.discord.services.RolePurpose
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.logger
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Discord community (`/admin/discord/community/…`), tab welcome: greeting with DM, farewell and auto roles.
 * Verification and role panels live in [DiscordVerificationController] and [DiscordRolePanelController];
 * shared parts in [DiscordCommunityPages].
 *
 * Right: `canManageDiscordCommunity` (admins always). Everything that triggers something in Discord runs
 * through `DiscordCommunityPublisher`, which refuses on an instance that does not send — button clicks always
 * go to the bot that sent the message. User input never ends in a 500.
 */
@Controller
class DiscordCommunityController(
    private val pages: DiscordCommunityPages,
    private val welcomeConfigService: DiscordWelcomeConfigService,
    private val messages: PanelMessages,
) {
    private val logger = logger()

    @GetMapping("/admin/discord/community")
    fun index(authentication: Authentication): String {
        pages.manager(authentication) ?: return NO_PERMISSION
        return WELCOME
    }

    @GetMapping("/admin/discord/community/welcome")
    fun welcome(model: Model, authentication: Authentication): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION

        val config = welcomeConfigService.get()
        pages.addCommon(model, webUser, "welcome")

        val channels = pages.textChannels()
        val roles = pages.roles()
        model.addAttribute("config", config)
        model.addAttribute("issues", welcomeIssues(config))
        model.addAttribute("triggers", DiscordJoinTrigger.entries)
        model.addAttribute("welcomeChannelOptions", pages.channelSelect(channels, config.welcomeChannelId))
        model.addAttribute("leaveChannelOptions", pages.channelSelect(channels, config.leaveChannelId))
        model.addAttribute("autoRoleOptions", pages.roleSelect(roles, config.autoRoleIds, requireAssignable = true))
        return "admin/discord-welcome"
    }

    private fun welcomeIssues(config: DiscordWelcomeConfig): List<IssueView> {
        val issues = mutableListOf<IssueView>()
        issues += pages.roleIssues(UiMessage("discord-admin.set.auto-roles"), config.autoRoleIds, RolePurpose.AUTO_ROLE)
        issues += pages.channelIssues(UiMessage("discord-admin.set.welcome-channel"), config.welcomeChannelId, ChannelPurpose.POST)
        issues += pages.channelIssues(UiMessage("discord-admin.set.leave-channel"), config.leaveChannelId, ChannelPurpose.POST)
        if (config.welcomeEnabled && config.welcomeChannelId == 0L) {
            issues += pages.warnIssue("discord-admin.welcome.issue.no-channel")
        }
        return issues
    }

    @PostMapping("/admin/discord/community/welcome/save")
    fun saveWelcome(
        @RequestParam(defaultValue = "false") welcomeEnabled: Boolean,
        @RequestParam(defaultValue = "0") welcomeChannelId: Long,
        @RequestParam(defaultValue = "ON_JOIN") welcomeTrigger: String,
        @RequestParam(defaultValue = "false") pingUser: Boolean,
        @ModelAttribute designForm: DesignForm,
        @RequestParam(defaultValue = "false") dmEnabled: Boolean,
        @RequestParam(defaultValue = "") dmContent: String,
        @RequestParam(defaultValue = "false") leaveEnabled: Boolean,
        @RequestParam(defaultValue = "0") leaveChannelId: Long,
        @RequestParam(defaultValue = "") leaveContent: String,
        @RequestParam(defaultValue = "false") autoRolesEnabled: Boolean,
        @RequestParam(defaultValue = "ON_JOIN") autoRoleTrigger: String,
        @RequestParam(required = false) autoRoleIds: List<Long>?,
        @RequestParam(defaultValue = "false") ignoreBots: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION

        val errors = mutableListOf<UiMessage>()
        val welcomeTriggerValue = pages.parseTrigger(welcomeTrigger, errors)
        val autoRoleTriggerValue = pages.parseTrigger(autoRoleTrigger, errors)
        val autoIds = autoRoleIds.orEmpty().filter { it > 0 }.toSet()
        val design = designForm.toDesign()

        if (welcomeEnabled && welcomeChannelId == 0L) errors += UiMessage("discord-admin.welcome.error.channel")
        if (leaveEnabled && leaveChannelId == 0L) errors += UiMessage("discord-admin.welcome.error.leave-channel")
        if (leaveEnabled && leaveContent.isBlank()) errors += UiMessage("discord-admin.welcome.error.leave-empty")
        if (dmEnabled && dmContent.isBlank()) errors += UiMessage("discord-admin.welcome.error.dm-empty")
        if (autoRolesEnabled && autoIds.isEmpty()) errors += UiMessage("discord-admin.welcome.error.auto-roles")

        val issues = pages.checkRoles("Auto-Rollen", UiMessage("discord-admin.set.auto-roles"), errors) {
            it.checkRoles(autoIds, RolePurpose.AUTO_ROLE)
        }
        // An empty design only matters if the greeting is sent at all.
        if (welcomeEnabled) errors += pages.validate(design, 0)

        if (pages.rejected(redirectAttributes, "discord-admin.not-saved", errors)) return WELCOME

        try {
            val config = welcomeConfigService.get()
            config.welcomeEnabled = welcomeEnabled
            config.welcomeChannelId = welcomeChannelId
            config.welcomeTrigger = welcomeTriggerValue!!
            config.pingUser = pingUser
            config.design = design
            config.dmEnabled = dmEnabled
            config.dmContent = dmContent.trim()
            config.leaveEnabled = leaveEnabled
            config.leaveChannelId = leaveChannelId
            config.leaveContent = leaveContent.trim()
            config.autoRolesEnabled = autoRolesEnabled
            config.autoRoleTrigger = autoRoleTriggerValue!!
            config.ignoreBots = ignoreBots
            config.autoRoleIds.clear()
            config.autoRoleIds.addAll(autoIds)
            welcomeConfigService.save(config, webUser.user.username)
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.welcome.saved") + pages.warningSuffix(issues))
        } catch (e: Exception) {
            logger.error("Saving welcome settings failed", e)
            pages.flashException(redirectAttributes, e)
        }
        return WELCOME
    }

    private companion object {
        const val WELCOME = "redirect:/admin/discord/community/welcome"
    }
}
