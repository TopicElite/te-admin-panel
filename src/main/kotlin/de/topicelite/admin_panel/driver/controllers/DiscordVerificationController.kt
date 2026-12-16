package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.DiscordVerificationConfig
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.services.ChannelPurpose
import de.topicelite.admin_panel.discord.services.DiscordCommunityModals
import de.topicelite.admin_panel.discord.services.DiscordCommunityPublisher
import de.topicelite.admin_panel.discord.services.DiscordVerificationConfigService
import de.topicelite.admin_panel.discord.services.RoleIssue
import de.topicelite.admin_panel.discord.services.RolePurpose
import de.topicelite.admin_panel.discord.services.VerificationRules
import de.topicelite.admin_panel.driver.controllers.DiscordCommunityPages.Companion.postedChannel
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/** Discord community, tab verification: the verification panel with optional rules window. */
@Controller
class DiscordVerificationController(
    private val pages: DiscordCommunityPages,
    private val verificationConfigService: DiscordVerificationConfigService,
    private val publisher: DiscordCommunityPublisher,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(DiscordCommunityController::class.java)

    @GetMapping("/admin/discord/community/verification")
    fun verification(model: Model, authentication: Authentication): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION

        val config = verificationConfigService.get()
        pages.addCommon(model, webUser, "verification")

        val channels = pages.textChannels()
        val roles = pages.roles()
        val msgChannelId = postedChannel(config.messageChannelId, config.channelId)
        model.addAttribute("config", config)
        model.addAttribute("issues", verificationIssues(config))
        model.addAttribute("buttonStyles", DiscordButtonStyle.entries)
        model.addAttribute("channelOptions", pages.channelSelect(channels, config.channelId))
        model.addAttribute("grantRoleOptions", pages.roleSelect(roles, config.grantRoleIds, requireAssignable = true))
        model.addAttribute("removeRoleOptions", pages.roleSelect(roles, config.removeRoleIds, requireAssignable = true))
        model.addAttribute("status", pages.status(msgChannelId, config.messageId))
        model.addAttribute("messageUrl", pages.messageUrl(msgChannelId, config.messageId))
        model.addAttribute("messageChannelId", msgChannelId)
        model.addAttribute("rulesMax", RULES_MAX)
        model.addAttribute("acceptanceCount", pages.safe("Regel-Bestätigungen") { verificationConfigService.acceptanceCount() } ?: 0L)
        model.addAttribute("acceptances", pages.safe("Regel-Bestätigungen") { acceptances() } ?: emptyList<AcceptanceView>())
        return "admin/discord-verification"
    }

    private fun verificationIssues(config: DiscordVerificationConfig): List<IssueView> =
        pages.roleIssues(UiMessage("discord-admin.set.grant-roles"), config.grantRoleIds, RolePurpose.VERIFICATION_GRANT) +
            pages.roleIssues(UiMessage("discord-admin.set.remove-roles"), config.removeRoleIds, RolePurpose.VERIFICATION_REMOVE) +
            pages.channelIssues(UiMessage("discord-admin.set.channel"), config.channelId, ChannelPurpose.PANEL)

    private fun acceptances(): List<AcceptanceView> =
        verificationConfigService.recentAcceptances().map { a ->
            val name = try { pages.guild.getMemberById(a.discordId)?.effectiveName } catch (e: Exception) { null }
            AcceptanceView(a.discordId, name, a.acceptedAt, a.viaFallback)
        }

    @PostMapping("/admin/discord/community/verification/save")
    fun saveVerification(
        @RequestParam(defaultValue = "false") enabled: Boolean,
        @RequestParam(defaultValue = "0") channelId: Long,
        @ModelAttribute designForm: DesignForm,
        @RequestParam(defaultValue = "") buttonLabel: String,
        @RequestParam(defaultValue = "") buttonEmoji: String,
        @RequestParam(defaultValue = "SUCCESS") buttonStyle: String,
        @RequestParam(defaultValue = "0") minAccountAgeDays: Int,
        @RequestParam(defaultValue = "") successMessage: String,
        @RequestParam(defaultValue = "") alreadyVerifiedMessage: String,
        @RequestParam(defaultValue = "") tooYoungMessage: String,
        @RequestParam(required = false) grantRoleIds: List<Long>?,
        @RequestParam(required = false) removeRoleIds: List<Long>?,
        @RequestParam(defaultValue = "false") rulesEnabled: Boolean,
        @RequestParam(defaultValue = "false") rulesFallback: Boolean,
        @RequestParam(defaultValue = "") rulesTitle: String,
        @RequestParam(defaultValue = "") rulesText: String,
        @RequestParam(defaultValue = "") rulesCheckboxText: String,
        @RequestParam(defaultValue = "") rulesQuestion: String,
        @RequestParam(defaultValue = "") rulesCorrectAnswer: String,
        @RequestParam(defaultValue = "") rulesWrongAnswers: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION

        val errors = mutableListOf<UiMessage>()
        val style = pages.parseStyle(buttonStyle, errors)
        val grantIds = grantRoleIds.orEmpty().filter { it > 0 }.toSet()
        val removeIds = removeRoleIds.orEmpty().filter { it > 0 }.toSet()
        val design = designForm.toDesign()

        if (enabled && channelId == 0L) errors += UiMessage("discord-admin.verification.error.channel")
        if (enabled && grantIds.isEmpty() && removeIds.isEmpty()) {
            errors += UiMessage("discord-admin.verification.error.no-roles")
        }
        if ((grantIds intersect removeIds).isNotEmpty()) errors += UiMessage("discord-admin.verification.error.overlap")
        if (buttonLabel.isBlank() && buttonEmoji.isBlank()) errors += UiMessage("discord-admin.verification.error.button")
        if (successMessage.isBlank() || alreadyVerifiedMessage.isBlank() || tooYoungMessage.isBlank()) {
            errors += UiMessage("discord-admin.verification.error.answers")
        }

        val issues = pages.checkRoles("Verifizierung", UiMessage("discord-admin.set.verification"), errors) {
            it.checkRoles(grantIds, RolePurpose.VERIFICATION_GRANT) + it.checkRoles(removeIds, RolePurpose.VERIFICATION_REMOVE)
        }
        val wrongAnswers = VerificationRules.splitAnswers(rulesWrongAnswers)
        errors += DiscordCommunityModals.validateRules(
            rulesEnabled,
            rulesTitle.trim(),
            rulesText.trim(),
            rulesCheckboxText.trim(),
            rulesQuestion.trim(),
            rulesCorrectAnswer.trim(),
            wrongAnswers,
        )
        // With rules window and fallback the message carries two buttons.
        errors += pages.validate(design, if (rulesEnabled && rulesFallback) 2 else 1)

        if (pages.rejected(redirectAttributes, "discord-admin.not-saved", errors)) return VERIFICATION

        try {
            val config = verificationConfigService.get()
            config.enabled = enabled
            config.channelId = channelId
            config.design = design
            config.buttonLabel = buttonLabel.trim()
            config.buttonEmoji = buttonEmoji.trim()
            config.buttonStyle = style!!
            config.minAccountAgeDays = minAccountAgeDays.coerceIn(0, MAX_ACCOUNT_AGE_DAYS)
            config.successMessage = successMessage.trim()
            config.alreadyVerifiedMessage = alreadyVerifiedMessage.trim()
            config.tooYoungMessage = tooYoungMessage.trim()
            config.grantRoleIds.clear()
            config.grantRoleIds.addAll(grantIds)
            config.removeRoleIds.clear()
            config.removeRoleIds.addAll(removeIds)
            config.rulesEnabled = rulesEnabled
            config.rulesFallback = rulesFallback
            config.rulesTitle = rulesTitle.trim()
            config.rulesText = rulesText.trim()
            config.rulesCheckboxText = rulesCheckboxText.trim()
            config.rulesQuestion = rulesQuestion.trim()
            config.rulesCorrectAnswer = rulesCorrectAnswer.trim()
            config.rulesWrongAnswers = wrongAnswers.joinToString("\n")
            val saved = verificationConfigService.save(config, webUser.user.username)
            flashSavedAndSynced(redirectAttributes, saved, issues)
        } catch (e: Exception) {
            logger.error("Saving verification failed", e)
            pages.flashException(redirectAttributes, e)
        }
        return VERIFICATION
    }

    /** A message already posted is updated right away, otherwise Discord keeps showing the old state. */
    private fun flashSavedAndSynced(redirectAttributes: RedirectAttributes, saved: DiscordVerificationConfig, issues: List<RoleIssue>) {
        var message = messages.get("discord-admin.verification.saved")
        var ok = true
        if (pages.sendsToDiscord() && saved.messageId != 0L) {
            val (publishOk, text) = pages.describe(publisher.publishVerification(false))
            ok = publishOk
            message = "$message $text"
        }
        redirectAttributes.addFlashAttribute(if (ok) "success" else "error", message + pages.warningSuffix(issues))
    }

    @PostMapping("/admin/discord/community/verification/send")
    fun sendVerification(
        @RequestParam(defaultValue = "false") forceNew: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION

        pages.flashPublish(redirectAttributes, UiMessage("discord-admin.set.verification")) { publisher.publishVerification(forceNew) }
        return VERIFICATION
    }

    @PostMapping("/admin/discord/community/verification/delete-message")
    fun deleteVerificationMessage(
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION

        if (!pages.sendsToDiscord()) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.sending-disabled"))
            return VERIFICATION
        }
        try {
            if (publisher.deleteVerificationMessage()) {
                redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.verification.message-deleted"))
            } else {
                redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.verification.error.delete"))
            }
        } catch (e: Exception) {
            logger.error("Deleting verification message failed", e)
            pages.flashException(redirectAttributes, e, "discord-admin.error.delete")
        }
        return VERIFICATION
    }

    private companion object {
        const val VERIFICATION = "redirect:/admin/discord/community/verification"

        /** Upper bound of the minimum account age, ten years. */
        const val MAX_ACCOUNT_AGE_DAYS = 3650

        val RULES_MAX = mapOf(
            "title" to DiscordCommunityModals.TITLE_MAX,
            "text" to DiscordCommunityModals.RULES_TEXT_MAX,
            "option" to DiscordCommunityModals.OPTION_MAX,
            "question" to DiscordCommunityModals.LABEL_MAX,
            "wrong" to DiscordCommunityModals.WRONG_ANSWERS_MAX,
        )
    }
}
