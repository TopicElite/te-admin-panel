package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import de.topicelite.admin_panel.discord.services.PanelMessageResult
import de.topicelite.admin_panel.discord.services.DiscordChoiceLabels
import de.topicelite.admin_panel.discord.services.TicketCategoryService
import de.topicelite.admin_panel.discord.services.TicketConfigAuditTrail
import de.topicelite.admin_panel.discord.services.TicketModalFieldInput
import de.topicelite.admin_panel.discord.services.TicketModalForm
import de.topicelite.admin_panel.discord.services.TicketSystemConfigService
import de.topicelite.admin_panel.enums.TicketRatingMode
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.modals.Modal
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Ticket configuration `/admin/ticket-config` (`canManageTicketConfig`): the page, ticket categories with their
 * roles and form fields. The global settings and the report section are saved by [TicketSystemConfigController].
 * Changes here never send a new ticket message to Discord, they only update an existing one, and each goes to the
 * audit log ([TicketConfigAuditTrail]).
 */
@Controller
class TicketConfigController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val ticketSystemConfigService: TicketSystemConfigService,
    private val ticketCategoryService: TicketCategoryService,
    private val discordGateway: DiscordGateway,
    private val planeConfig: PlaneConfig,
    private val fiveMApiService: FiveMApiService,
    private val messages: PanelMessages,
    private val auditTrail: TicketConfigAuditTrail,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    /** Plane-Projekt der Kategorie: leer (kein Knopf) oder ein Kürzel aus `PlaneConfig.todoProjects()`. */
    private fun parsePlaneProjectKey(value: String): String {
        val key = value.trim()
        require(key.isEmpty() || key in planeConfig.todoProjects()) { messages.get("discord-admin.ticket.error.plane-project", key) }
        return key
    }

    /** Role IDs from the form, reduced to roles of the guild (never @everyone); none → no Discord call. */
    private fun guildRoleIds(ids: Collection<Long>?): MutableSet<Long> =
        if (ids.isNullOrEmpty()) mutableSetOf() else existingRoleIds(ids) { guild.getRoleById(it) }

    private fun discordOptions(): Triple<List<DiscordSelectOption>, List<DiscordSelectOption>, List<DiscordSelectOption>> {
        // Ohne verschleierte Kanäle: die sieht der Bot nicht, ihr Name im Cache ist nicht echt.
        val channels = guild.textChannels.filterNot { it.isObfuscated }.sortedBy { it.position }
            .map { DiscordSelectOption(it.idLong, DiscordChoiceLabels.textChannel(it.name, it.parentCategory?.name)) }
        val categories = guild.categories.filterNot { it.isObfuscated }.sortedBy { it.position }
            .map { DiscordSelectOption(it.idLong, DiscordChoiceLabels.category(it.name)) }
        val roles = guild.roles.filter { !it.isPublicRole && !it.isManaged }.sortedByDescending { it.position }
            .map { DiscordSelectOption(it.idLong, it.name) }
        return Triple(channels, categories, roles)
    }

    @GetMapping("/admin/ticket-config")
    fun index(
        model: Model,
        authentication: Authentication,
        @RequestParam(required = false) selectedCatId: Long?
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        val categories = ticketCategoryService.getAllSorted()
        val selectedCat = if (selectedCatId != null) categories.firstOrNull { it.id == selectedCatId } else null
        val (textChannels, discordCategories, discordRoles) = discordOptions()

        model.addAttribute("webUser", webUser)
        model.addAttribute("config", ticketSystemConfigService.getConfig())
        model.addAttribute("categories", categories)
        model.addAttribute("modalFieldStyles", ModalFieldStyle.entries.toTypedArray())
        model.addAttribute("selectedCat", selectedCat)
        model.addAttribute("discordTextChannels", textChannels)
        model.addAttribute("ticketChannelLabel", textChannels.firstOrNull { it.id == ticketSystemConfigService.getConfig()?.ticketChannelId }?.label)
        model.addAttribute("discordCategories", discordCategories)
        model.addAttribute("discordRoles", discordRoles)
        model.addAttribute("discordCategoryMap", discordCategories.associate { it.id to it.label })
        model.addAttribute("discordRoleMap", discordRoles.associate { it.id to it.label })
        model.addAttribute("planeProjects", planeConfig.todoProjects())
        model.addAttribute("planeActive", planeConfig.apiReady())

        return "admin/ticket-config"
    }

    private fun parseRatingMode(value: String): TicketRatingMode =
        runCatching { TicketRatingMode.valueOf(value) }.getOrDefault(TicketRatingMode.OFF)

    @PostMapping("/admin/ticket-config/categories")
    fun createCategory(
        @RequestParam label: String,
        @RequestParam(defaultValue = "") emoji: String,
        @RequestParam name: String,
        @RequestParam discordCategoryId: Long,
        @RequestParam(defaultValue = "") openingMessage: String,
        @RequestParam(defaultValue = "0") sortOrder: Int,
        @RequestParam(defaultValue = "0") pingRoleId: Long,
        @RequestParam(defaultValue = "false") hidden: Boolean,
        @RequestParam(defaultValue = "") thumbnailUrl: String,
        @RequestParam(defaultValue = "") imageUrl: String,
        @RequestParam(defaultValue = "OFF") ratingMode: String,
        @RequestParam(defaultValue = "") planeProjectKey: String,
        @RequestParam(required = false) roleIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val category = TicketCategory(
                label = label,
                emoji = emoji,
                name = name,
                discordCategoryId = discordCategoryId,
                openingMessage = openingMessage,
                sortOrder = sortOrder,
                pingRoleId = pingRoleId,
                hidden = hidden,
                thumbnailUrl = thumbnailUrl,
                imageUrl = imageUrl,
                ratingMode = parseRatingMode(ratingMode),
                planeProjectKey = parsePlaneProjectKey(planeProjectKey),
                permittedRoleIds = guildRoleIds(roleIds),
            )
            val saved = ticketCategoryService.save(category)
            auditTrail.categoryCreated(saved, webUser)
            redirectAttributes.addFlashAttribute("success", withMessageNote(messages.get("discord-admin.ticket.category-created", label)))
            TICKET_CONFIG
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.create", e.message ?: ""))
            TICKET_CONFIG
        }
    }

    @PostMapping("/admin/ticket-config/categories/{id}/save")
    fun saveCategory(
        @PathVariable id: Long,
        @RequestParam label: String,
        @RequestParam(defaultValue = "") emoji: String,
        @RequestParam name: String,
        @RequestParam discordCategoryId: Long,
        @RequestParam(defaultValue = "") openingMessage: String,
        @RequestParam(defaultValue = "0") sortOrder: Int,
        @RequestParam(defaultValue = "0") pingRoleId: Long,
        @RequestParam(defaultValue = "false") hidden: Boolean,
        @RequestParam(defaultValue = "") thumbnailUrl: String,
        @RequestParam(defaultValue = "") imageUrl: String,
        @RequestParam(defaultValue = "OFF") ratingMode: String,
        @RequestParam(defaultValue = "") planeProjectKey: String,
        @RequestParam(required = false) roleIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val category = ticketCategoryService.getById(id)
            val before = TicketConfigAuditTrail.categorySnapshot(category)
            category.label = label
            category.emoji = emoji
            category.name = name
            category.discordCategoryId = discordCategoryId
            category.openingMessage = openingMessage
            category.sortOrder = sortOrder
            category.pingRoleId = pingRoleId
            category.hidden = hidden
            category.thumbnailUrl = thumbnailUrl
            category.imageUrl = imageUrl
            category.ratingMode = parseRatingMode(ratingMode)
            category.planeProjectKey = parsePlaneProjectKey(planeProjectKey)
            category.permittedRoleIds = guildRoleIds(roleIds)
            ticketCategoryService.save(category)
            auditTrail.categorySaved(before, category, webUser)
            redirectAttributes.addFlashAttribute("success", withMessageNote(messages.get("discord-admin.ticket.category-saved", label)))
            TICKET_CONFIG
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.save", e.message ?: ""))
            TICKET_CONFIG
        }
    }

    @PostMapping("/admin/ticket-config/categories/{id}/delete")
    fun deleteCategory(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val before = ticketCategoryService.getById(id)
            ticketCategoryService.delete(id)
            auditTrail.categoryDeleted(before, webUser)
            // War sie die Einspruchs-Kategorie, ist der Einspruch damit aus (kein Button ohne Ziel)
            ticketSystemConfigService.getConfig()?.takeIf { it.appealCategoryId == id }?.let {
                it.appealCategoryId = null
                ticketSystemConfigService.saveConfig(it)
            }
            // War sie die Report-Kategorie, ist `/report` damit aus
            ticketSystemConfigService.getConfig()?.takeIf { it.reportCategoryId == id }?.let {
                it.reportCategoryId = null
                ticketSystemConfigService.saveConfig(it)
                fiveMApiService.reportConfigReload()
            }
            redirectAttributes.addFlashAttribute("success", withMessageNote(messages.get("discord-admin.ticket.category-deleted")))
            TICKET_CONFIG
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.delete", e.message ?: ""))
            TICKET_CONFIG
        }
    }

    @PostMapping("/admin/ticket-config/categories/{id}/fields")
    fun addField(
        @PathVariable id: Long,
        @RequestParam label: String,
        @RequestParam(defaultValue = "") placeholder: String,
        @RequestParam(defaultValue = "false") required: Boolean,
        @RequestParam style: ModalFieldStyle,
        @RequestParam(defaultValue = "0") sortOrder: Int,
        @RequestParam(defaultValue = "") description: String,
        @RequestParam(defaultValue = "") options: String,
        @RequestParam(defaultValue = "1") minValues: Int,
        @RequestParam(defaultValue = "1") maxValues: Int,
        @RequestParam(defaultValue = "") fileTypes: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val category = ticketCategoryService.getById(id)
            // Discord erlaubt höchstens 5 Komponenten je Modal — ein Infotext zählt mit.
            if (category.modalFields.size >= Modal.MAX_COMPONENTS) {
                redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.ticket.error.max-fields", Modal.MAX_COMPONENTS))
                return category(id)
            }
            val input = TicketModalForm.normalize(
                TicketModalFieldInput(label, placeholder, required, style, sortOrder, description, options, minValues, maxValues, fileTypes)
            )
            TicketModalForm.validate(input)?.let { message ->
                redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.ticket.error.field-not-added", message))
                return category(id)
            }
            ticketCategoryService.addModalField(id, input)
            auditTrail.fieldAdded(id, TicketConfigAuditTrail.fieldSnapshot(input), webUser)
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.ticket.field-added", input.label))
            category(id)
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.add", e.message ?: ""))
            category(id)
        }
    }

    @PostMapping("/admin/ticket-config/categories/{id}/roles")
    fun addRole(
        @PathVariable id: Long,
        @RequestParam roleId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val category = ticketCategoryService.getById(id)
            val added = guildRoleIds(listOf(roleId)).ifEmpty { throw IllegalArgumentException(messages.get("discord-admin.ticket.error.unknown-role")) }
            if (category.permittedRoleIds.addAll(added)) {
                ticketCategoryService.save(category)
                auditTrail.roleAdded(id, roleId, webUser)
            }
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.ticket.role-added"))
            category(id)
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.add", e.message ?: ""))
            category(id)
        }
    }

    @PostMapping("/admin/ticket-config/categories/{id}/roles/{roleId}/remove")
    fun removeRole(
        @PathVariable id: Long,
        @PathVariable roleId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val category = ticketCategoryService.getById(id)
            if (category.permittedRoleIds.remove(roleId)) {
                ticketCategoryService.save(category)
                auditTrail.roleRemoved(id, roleId, webUser)
            }
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.ticket.role-removed"))
            category(id)
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.remove", e.message ?: ""))
            category(id)
        }
    }

    @PostMapping("/admin/ticket-config/fields/{fieldId}/delete")
    fun deleteField(
        @PathVariable fieldId: Long,
        @RequestParam(required = false) selectedCatId: Long?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        return try {
            val before = ticketCategoryService.getModalField(fieldId)
            val categoryId = ticketCategoryService.deleteModalField(fieldId)
            auditTrail.fieldDeleted(categoryId, fieldId, TicketConfigAuditTrail.fieldSnapshot(before), webUser)
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.ticket.field-deleted"))
            category(selectedCatId ?: categoryId)
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.delete", e.message ?: ""))
            selectedCatId?.let(::category) ?: TICKET_CONFIG
        }
    }

    @PostMapping("/admin/ticket-config/fields/{fieldId}/save")
    fun saveField(
        @PathVariable fieldId: Long,
        @RequestParam label: String,
        @RequestParam(defaultValue = "") placeholder: String,
        @RequestParam(defaultValue = "false") required: Boolean,
        @RequestParam style: ModalFieldStyle,
        @RequestParam(defaultValue = "0") sortOrder: Int,
        @RequestParam(defaultValue = "") description: String,
        @RequestParam(defaultValue = "") options: String,
        @RequestParam(defaultValue = "1") minValues: Int,
        @RequestParam(defaultValue = "1") maxValues: Int,
        @RequestParam(defaultValue = "") fileTypes: String,
        @RequestParam(required = false) selectedCatId: Long?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        val back = selectedCatId?.let(::category) ?: TICKET_CONFIG
        return try {
            val input = TicketModalForm.normalize(
                TicketModalFieldInput(label, placeholder, required, style, sortOrder, description, options, minValues, maxValues, fileTypes)
            )
            TicketModalForm.validate(input)?.let { message ->
                redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.ticket.error.field-not-saved", message))
                return back
            }
            val before = TicketConfigAuditTrail.fieldSnapshot(ticketCategoryService.getModalField(fieldId))
            val categoryId = ticketCategoryService.updateModalField(fieldId, input)
            auditTrail.fieldSaved(categoryId, fieldId, before, TicketConfigAuditTrail.fieldSnapshot(input), webUser)
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.ticket.field-saved", input.label))
            category(selectedCatId ?: categoryId)
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.save", e.message ?: ""))
            back
        }
    }

    /** Back to the page with the form fields of category [id] open, scrolled to them. */
    private fun category(id: Long) = "$TICKET_CONFIG?selectedCatId=$id#ticket-fields"

    /**
     * A category change changes the buttons of the ticket message: the message in Discord is updated, never sent
     * anew. Only an update or a problem is worth a word behind [text].
     */
    private fun withMessageNote(text: String): String {
        val result = ticketSystemConfigService.refreshPanelMessage(ticketCategoryService.getAllSorted())
        return if (result in QUIET_RESULTS) text else "$text ${messages.get(result.messageKey)}"
    }

    companion object {
        const val TICKET_CONFIG = "redirect:/admin/ticket-config"

        private val QUIET_RESULTS = setOf(PanelMessageResult.NO_MESSAGE, PanelMessageResult.NO_CHANNEL, PanelMessageResult.NOT_SENDING)

        fun mayManage(webUser: WebUser) = webUser.administrator || webUser.permissions.canManageTicketConfig

        /**
         * The IDs of [ids] that [lookup] finds as roles, without the public role. Who may see a category's
         * tickets is decided by these IDs, so only what the guild really has is stored.
         */
        internal fun existingRoleIds(ids: Collection<Long>, lookup: (Long) -> Role?): MutableSet<Long> =
            ids.asSequence().mapNotNull(lookup).filterNot { it.isPublicRole }.mapTo(mutableSetOf()) { it.idLong }
    }
}
