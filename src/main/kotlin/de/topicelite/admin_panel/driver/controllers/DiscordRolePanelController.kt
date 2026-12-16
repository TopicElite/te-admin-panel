package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.DiscordRolePanel
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.enums.DiscordRolePanelMode
import de.topicelite.admin_panel.discord.services.ChannelPurpose
import de.topicelite.admin_panel.discord.services.DiscordCommunityModals
import de.topicelite.admin_panel.discord.services.DiscordCommunityPublisher
import de.topicelite.admin_panel.discord.services.DiscordRolePanelService
import de.topicelite.admin_panel.discord.services.DiscordRoleOption
import de.topicelite.admin_panel.discord.services.RoleIssue
import de.topicelite.admin_panel.discord.services.RolePanelRejected
import de.topicelite.admin_panel.discord.services.RolePurpose
import de.topicelite.admin_panel.driver.controllers.DiscordCommunityPages.Companion.postedChannel
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/** Discord community, tab role panels: panels and their role buttons. Every change updates a posted panel at once. */
@Controller
class DiscordRolePanelController(
    private val pages: DiscordCommunityPages,
    private val rolePanelService: DiscordRolePanelService,
    private val publisher: DiscordCommunityPublisher,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(DiscordCommunityController::class.java)

    @GetMapping("/admin/discord/community/role-panels")
    fun rolePanels(
        @RequestParam(required = false) panelId: Long?,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION

        val panels = rolePanelService.getAll()
        val selected = panelId?.let { id -> panels.firstOrNull { it.id == id } }
        pages.addCommon(model, webUser, "role-panels")

        val roles = pages.roles()
        val issues = mutableListOf<IssueView>()
        if (selected != null) {
            issues += selectedPanelIssues(selected)
            addSelectedPanel(model, selected, roles)
        } else if (panelId != null) {
            issues += pages.warnIssue("discord-admin.panel.error.gone")
        }

        model.addAttribute("panels", panels)
        model.addAttribute("panelStatus", panels.associate { p -> p.id to pages.status(postedChannel(p.messageChannelId, p.channelId), p.messageId) })
        model.addAttribute("selected", selected)
        model.addAttribute("issues", issues)
        model.addAttribute("modes", DiscordRolePanelMode.entries)
        model.addAttribute("buttonStyles", DiscordButtonStyle.entries)
        model.addAttribute("maxButtons", DiscordRolePanelService.MAX_BUTTONS)
        model.addAttribute("dialogMax", DIALOG_MAX)
        // All roles, nothing locked: otherwise an existing button whose role became a problem could not be opened.
        model.addAttribute("buttonRoleOptions", roles)
        model.addAttribute("roleColors", roles.associate { it.id to (it.colorHex ?: "") })
        return "admin/discord-role-panels"
    }

    private fun selectedPanelIssues(panel: DiscordRolePanel): List<IssueView> =
        pages.channelIssues(UiMessage("discord-admin.set.channel"), panel.channelId, ChannelPurpose.PANEL) +
            pages.roleIssues(UiMessage("discord-admin.set.required-roles"), panel.requiredRoleIds, RolePurpose.REQUIRED) +
            pages.roleIssues(UiMessage("discord-admin.set.buttons"), panel.buttons.map { it.roleId }, RolePurpose.SELF_ROLE)

    private fun addSelectedPanel(model: Model, panel: DiscordRolePanel, roles: List<DiscordRoleOption>) {
        val msgChannelId = postedChannel(panel.messageChannelId, panel.channelId)
        model.addAttribute("channelOptions", pages.channelSelect(pages.textChannels(), panel.channelId))
        model.addAttribute("requiredRoleOptions", pages.roleSelect(roles, panel.requiredRoleIds, requireAssignable = false))
        model.addAttribute("messageUrl", pages.messageUrl(msgChannelId, panel.messageId))
        model.addAttribute("messageChannelId", msgChannelId)
        // Which Discord component the selection window uses for the saved state.
        model.addAttribute(
            "dialogComponent",
            messages.get(DiscordCommunityModals.roleDialogComponent(panel.mode, panel.buttons.size)),
        )
    }

    @PostMapping("/admin/discord/community/role-panels/create")
    fun createRolePanel(
        @RequestParam(defaultValue = "") name: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION

        val trimmed = name.trim().take(MAX_NAME_LENGTH)
        if (trimmed.isBlank()) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.panel.error.name"))
            return ROLE_PANELS
        }
        return try {
            val panel = rolePanelService.create(trimmed, webUser.user.username)
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.panel.created", trimmed))
            panelRedirect(panel.id)
        } catch (e: Exception) {
            logger.error("Creating role panel failed", e)
            pages.flashException(redirectAttributes, e, "discord-admin.error.create")
            ROLE_PANELS
        }
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/save")
    fun saveRolePanel(
        @PathVariable id: Long,
        @RequestParam(defaultValue = "") name: String,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        @RequestParam(defaultValue = "0") channelId: Long,
        @RequestParam(defaultValue = "TOGGLE") mode: String,
        @RequestParam(required = false) requiredRoleIds: List<Long>?,
        @ModelAttribute designForm: DesignForm,
        @RequestParam(defaultValue = "") dialogButtonLabel: String,
        @RequestParam(defaultValue = "") dialogButtonEmoji: String,
        @RequestParam(defaultValue = "PRIMARY") dialogButtonStyle: String,
        @RequestParam(defaultValue = "") dialogTitle: String,
        @RequestParam(defaultValue = "") dialogDescription: String,
        @RequestParam(defaultValue = "false") dialogFallback: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = pages.manager(authentication) ?: return NO_PERMISSION
        val back = panelRedirect(id)

        val panel = rolePanelService.get(id) ?: return notFound(redirectAttributes)

        val errors = mutableListOf<UiMessage>()
        val modeValue = DiscordRolePanelMode.entries.firstOrNull { it.name == mode }
        if (modeValue == null) errors += UiMessage("discord-admin.panel.error.mode")
        val trimmedName = name.trim().take(MAX_NAME_LENGTH)
        if (trimmedName.isBlank()) errors += UiMessage("discord-admin.panel.error.name-empty")
        val requiredIds = requiredRoleIds.orEmpty().filter { it > 0 }.toSet()
        val design = designForm.toDesign()

        val issues = pages.checkRoles("benötigte Rollen", UiMessage("discord-admin.set.required-roles"), errors) {
            it.checkRoles(requiredIds, RolePurpose.REQUIRED)
        }
        val dialogStyle = pages.parseStyle(dialogButtonStyle, errors)
        val dialog = DialogFields(dialogButtonLabel.trim(), dialogButtonEmoji.trim(), dialogTitle.trim(), dialogDescription.trim())
        val dialogMode = modeValue?.dialog == true
        if (dialogMode) errors += dialog.problems()
        errors += pages.validate(design, buttonCount(panel, dialogMode, dialogFallback))

        if (pages.rejected(redirectAttributes, "discord-admin.not-saved", errors)) return back

        return try {
            panel.name = trimmedName
            panel.enabled = enabled
            panel.channelId = channelId
            panel.mode = modeValue!!
            panel.design = design
            // Dialog fields are kept without dialog mode too, but only once they are valid.
            if (dialogMode || dialog.problems().isEmpty()) dialog.applyTo(panel)
            panel.dialogButtonStyle = dialogStyle!!
            panel.dialogFallback = dialogFallback
            panel.requiredRoleIds.clear()
            panel.requiredRoleIds.addAll(requiredIds)
            rolePanelService.save(panel, webUser.user.username)
            flashWithSync(redirectAttributes, id, UiMessage("discord-admin.panel.saved"), issues)
            back
        } catch (e: Exception) {
            logger.error("Saving role panel {} failed", id, e)
            pages.flashException(redirectAttributes, e)
            back
        }
    }

    /** In dialog mode the message carries only the dialog button (plus the fallback) instead of the role buttons. */
    private fun buttonCount(panel: DiscordRolePanel, dialogMode: Boolean, dialogFallback: Boolean): Int = when {
        !dialogMode -> panel.buttons.size
        dialogFallback -> 2
        else -> 1
    }

    private data class DialogFields(val buttonLabel: String, val buttonEmoji: String, val title: String, val description: String) {
        fun problems(): List<UiMessage> = DiscordCommunityModals.validateRoleDialog(buttonLabel, buttonEmoji, title, description)

        fun applyTo(panel: DiscordRolePanel) {
            panel.dialogButtonLabel = buttonLabel
            panel.dialogButtonEmoji = buttonEmoji
            panel.dialogTitle = title
            panel.dialogDescription = description
        }
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/send")
    fun sendRolePanel(
        @PathVariable id: Long,
        @RequestParam(defaultValue = "false") forceNew: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION

        pages.flashPublish(redirectAttributes, UiMessage("discord-admin.set.panel")) { publisher.publishRolePanel(id, forceNew) }
        return panelRedirect(id)
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/delete")
    fun deleteRolePanel(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION

        val panel = rolePanelService.get(id) ?: return notFound(redirectAttributes)
        return try {
            // Message first, then the record: the other way round a dead post would stay whose buttons only
            // answer "no longer active".
            val messageDeleted = deletePanelMessage(id, panel)
            rolePanelService.delete(id)
            val text = if (messageDeleted) {
                messages.get("discord-admin.panel.deleted", panel.name)
            } else {
                messages.get("discord-admin.panel.deleted-message-left", panel.name)
            }
            redirectAttributes.addFlashAttribute(if (messageDeleted) "success" else "error", text)
            ROLE_PANELS
        } catch (e: Exception) {
            logger.error("Deleting role panel {} failed", id, e)
            pages.flashException(redirectAttributes, e, "discord-admin.error.delete")
            panelRedirect(id)
        }
    }

    private fun deletePanelMessage(id: Long, panel: DiscordRolePanel): Boolean {
        if (panel.messageId == 0L || !pages.sendsToDiscord()) return true
        return runCatching { publisher.deleteRolePanelMessage(id) }
            .onFailure { logger.warn("Deleting panel message {} failed: {}", id, it.message) }
            .getOrDefault(false)
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/buttons/add")
    fun addButton(
        @PathVariable id: Long,
        @RequestParam(defaultValue = "0") roleId: Long,
        @RequestParam(defaultValue = "") label: String,
        @RequestParam(defaultValue = "") emoji: String,
        @RequestParam(defaultValue = "SECONDARY") style: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION
        rolePanelService.get(id) ?: return notFound(redirectAttributes)

        val errors = mutableListOf<UiMessage>()
        val styleValue = pages.parseStyle(style, errors)
        val issues = checkButtonRole(roleId, errors)
        if (pages.rejected(redirectAttributes, "discord-admin.button.not-added", errors)) return panelRedirect(id)
        return try {
            rolePanelService.addButton(id, roleId, label.trim(), emoji.trim(), styleValue!!)
            flashWithSync(redirectAttributes, id, UiMessage("discord-admin.button.added"), issues)
            panelRedirect(id)
        } catch (e: RolePanelRejected) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.problem))
            panelRedirect(id)
        } catch (e: Exception) {
            logger.error("Creating button for panel {} failed", id, e)
            pages.flashException(redirectAttributes, e, "discord-admin.error.create")
            panelRedirect(id)
        }
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/buttons/{buttonId}/save")
    fun saveButton(
        @PathVariable id: Long,
        @PathVariable buttonId: Long,
        @RequestParam(defaultValue = "0") roleId: Long,
        @RequestParam(defaultValue = "") label: String,
        @RequestParam(defaultValue = "") emoji: String,
        @RequestParam(defaultValue = "SECONDARY") style: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION
        missingButton(id, buttonId, redirectAttributes)?.let { return it }

        val errors = mutableListOf<UiMessage>()
        val styleValue = pages.parseStyle(style, errors)
        val issues = checkButtonRole(roleId, errors)
        if (pages.rejected(redirectAttributes, "discord-admin.button.not-saved", errors)) return panelRedirect(id)
        return try {
            rolePanelService.updateButton(buttonId, roleId, label.trim(), emoji.trim(), styleValue!!)
            flashWithSync(redirectAttributes, id, UiMessage("discord-admin.button.saved"), issues)
            panelRedirect(id)
        } catch (e: RolePanelRejected) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.problem))
            panelRedirect(id)
        } catch (e: Exception) {
            logger.error("Saving button {} failed", buttonId, e)
            pages.flashException(redirectAttributes, e)
            panelRedirect(id)
        }
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/buttons/{buttonId}/delete")
    fun deleteButton(
        @PathVariable id: Long,
        @PathVariable buttonId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION
        missingButton(id, buttonId, redirectAttributes)?.let { return it }

        return try {
            rolePanelService.deleteButton(buttonId)
            flashWithSync(redirectAttributes, id, UiMessage("discord-admin.button.removed"), emptyList())
            panelRedirect(id)
        } catch (e: Exception) {
            logger.error("Deleting button {} failed", buttonId, e)
            pages.flashException(redirectAttributes, e, "discord-admin.error.remove")
            panelRedirect(id)
        }
    }

    @PostMapping("/admin/discord/community/role-panels/{id}/buttons/{buttonId}/move")
    fun moveButton(
        @PathVariable id: Long,
        @PathVariable buttonId: Long,
        @RequestParam(defaultValue = "up") dir: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        pages.manager(authentication) ?: return NO_PERMISSION
        missingButton(id, buttonId, redirectAttributes)?.let { return it }

        return try {
            rolePanelService.moveButton(buttonId, dir != "down")
            flashWithSync(redirectAttributes, id, UiMessage("discord-admin.button.moved"), emptyList())
            panelRedirect(id)
        } catch (e: Exception) {
            logger.error("Moving button {} failed", buttonId, e)
            pages.flashException(redirectAttributes, e, "discord-admin.error.move")
            panelRedirect(id)
        }
    }

    /** Checks the role of a button; blocking problems go to [errors], the rest is returned. */
    private fun checkButtonRole(roleId: Long, errors: MutableList<UiMessage>): List<RoleIssue> {
        if (roleId <= 0L) {
            errors += UiMessage("discord-admin.panel.error.role-missing")
            return emptyList()
        }
        return pages.checkRoles("Button", UiMessage("discord-admin.set.role"), errors, "discord-admin.error.role-unchecked") {
            it.checkRoles(listOf(roleId), RolePurpose.SELF_ROLE)
        }
    }

    /**
     * After a change to a panel that is already posted (and this instance sends), the Discord message is
     * updated right away; the result is appended to the flash message.
     */
    private fun flashWithSync(redirectAttributes: RedirectAttributes, panelId: Long, base: UiMessage, issues: List<RoleIssue>) {
        var ok = true
        var text = messages.get(base)
        val posted = pages.sendsToDiscord() && (rolePanelService.get(panelId)?.messageId ?: 0L) != 0L
        if (posted) {
            val (publishOk, publishText) = try {
                pages.describe(publisher.publishRolePanel(panelId, false))
            } catch (e: Exception) {
                logger.error("Updating panel {} after change failed", panelId, e)
                false to messages.get("discord-admin.sync.failed", e.message ?: "")
            }
            ok = publishOk
            text = "$text $publishText"
        }
        redirectAttributes.addFlashAttribute(if (ok) "success" else "error", text + pages.warningSuffix(issues))
    }

    private fun panelRedirect(id: Long?) = "redirect:/admin/discord/community/role-panels?panelId=$id"

    private fun notFound(redirectAttributes: RedirectAttributes): String {
        redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.panel.error.gone"))
        return ROLE_PANELS
    }

    /** The redirect with an error if the panel or its button is gone, else `null`. */
    private fun missingButton(panelId: Long, buttonId: Long, redirectAttributes: RedirectAttributes): String? {
        val panel = rolePanelService.get(panelId) ?: return notFound(redirectAttributes)
        if (panel.buttons.any { it.id == buttonId }) return null
        redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.button.error.gone"))
        return panelRedirect(panelId)
    }

    private companion object {
        const val ROLE_PANELS = "redirect:/admin/discord/community/role-panels"
        const val MAX_NAME_LENGTH = 100

        val DIALOG_MAX = mapOf(
            "title" to DiscordCommunityModals.TITLE_MAX,
            "description" to DiscordCommunityModals.DESCRIPTION_MAX,
        )
    }
}
