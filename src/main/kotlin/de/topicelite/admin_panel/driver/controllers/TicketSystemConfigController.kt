package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.discord.services.PanelMessageResult
import de.topicelite.admin_panel.discord.services.TicketCategoryService
import de.topicelite.admin_panel.discord.services.TicketConfigAuditTrail
import de.topicelite.admin_panel.discord.services.TicketSystemConfigService
import de.topicelite.admin_panel.driver.controllers.TicketConfigController.Companion.TICKET_CONFIG
import de.topicelite.admin_panel.driver.controllers.TicketConfigController.Companion.mayManage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * The global ticket settings on `/admin/ticket-config`: the ticket message (save, send/update) and the section
 * "reports from the game". Every change goes to the audit log ([TicketConfigAuditTrail]). Categories, roles and form fields are in [TicketConfigController].
 */
@Controller
class TicketSystemConfigController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val ticketSystemConfigService: TicketSystemConfigService,
    private val ticketCategoryService: TicketCategoryService,
    private val fiveMApiService: FiveMApiService,
    private val messages: PanelMessages,
    private val auditTrail: TicketConfigAuditTrail,
) {
    /**
     * Saves the system form. **Never sends a message to Discord**: an existing ticket message is updated, a new one
     * only comes from [sendMessage]. Channel and title may be left empty — without a channel there is no ticket
     * message (a message from before stays in Discord, the panel forgets it).
     */
    @PostMapping("/admin/ticket-config/save")
    fun saveConfig(
        @RequestParam(required = false) ticketChannelId: Long?,
        @RequestParam(defaultValue = "0") closedCategoryId: Long,
        @RequestParam(defaultValue = "") embedTitle: String,
        @RequestParam(defaultValue = "") embedDescription: String,
        @RequestParam(defaultValue = "") imageUrl: String,
        @RequestParam(defaultValue = "") thumbnailUrl: String,
        @RequestParam(defaultValue = "") footerText: String,
        @RequestParam(required = false) appealCategoryId: Long?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        // Appeal category: empty = off; an unknown id is not stored (a button without target).
        if (appealCategoryId != null && !categoryExists(appealCategoryId)) {
            return flashError(redirectAttributes, messages.get("discord-admin.ticket.error.appeal-category"))
        }
        val channelId = ticketChannelId ?: 0L

        try {
            val existing = ticketSystemConfigService.getConfig()
            val before = existing?.let(TicketConfigAuditTrail::configSnapshot)
            // A new channel needs a new ticket message; the old one stays where it is.
            val oldMessageLeft = existing != null && existing.ticketChannelId != channelId && existing.ticketMessageId != 0L
            val config = existing ?: TicketSystemConfig(embedTitle = embedTitle, embedDescription = embedDescription)
            if (oldMessageLeft) config.ticketMessageId = 0L
            config.ticketChannelId = channelId
            config.closedCategoryId = closedCategoryId
            config.embedTitle = embedTitle.trim()
            config.embedDescription = embedDescription.trim()
            config.imageUrl = imageUrl.trim()
            config.thumbnailUrl = thumbnailUrl.trim()
            config.footerText = footerText.trim()
            config.appealCategoryId = appealCategoryId
            ticketSystemConfigService.saveConfig(config)
            auditTrail.configSaved(before, config, webUser)

            val result = ticketSystemConfigService.refreshPanelMessage(ticketCategoryService.getAllSorted())
            val notes = listOfNotNull(
                messages.get("discord-admin.ticket.config-saved"),
                messages.get(result.messageKey),
                if (oldMessageLeft) messages.get("discord-admin.ticket.message.old-stays") else null,
            )
            redirectAttributes.addFlashAttribute("success", notes.joinToString(" "))
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.save", e.message ?: ""))
        }
        return TICKET_CONFIG
    }

    /**
     * Section "reports from the game" (`/report`) and the switch for adding silently to the internal thread. Own
     * form, so it does not depend on the ticket embed. After saving te_staff reloads the values
     * (`/v1/report/config/reload`). Depth: `docs/handbook/discord.md#reports`.
     */
    @PostMapping("/admin/ticket-config/reports/save")
    fun saveReportConfig(
        @RequestParam(required = false) reportCategoryId: Long?,
        @RequestParam(defaultValue = "30") reportRadius: Int,
        @RequestParam(defaultValue = "15") reportMaxPlayers: Int,
        @RequestParam(defaultValue = "10") reportCooldownMinutes: Int,
        @RequestParam(defaultValue = "10") reportHourlyLimit: Int,
        @RequestParam(defaultValue = "90") reportImageRetentionDays: Int,
        @RequestParam(defaultValue = "false") reportScreenshots: Boolean,
        @RequestParam(defaultValue = "false") reportScreenshotStaff: Boolean,
        @RequestParam(defaultValue = "false") internThreadSilentAdd: Boolean,
        @RequestParam(defaultValue = "false") reportNotifyPlayers: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        val config = ticketSystemConfigService.getConfig()
            ?: return flashError(redirectAttributes, messages.get("discord-admin.ticket.error.config-first"))
        val before = TicketConfigAuditTrail.reportSnapshot(config)
        if (reportCategoryId != null && !categoryExists(reportCategoryId)) {
            return flashError(redirectAttributes, messages.get("discord-admin.ticket.error.report-category"))
        }
        reportLimitError(reportRadius, reportMaxPlayers, reportCooldownMinutes, reportHourlyLimit, reportImageRetentionDays)
            ?.let { return flashError(redirectAttributes, messages.get(it)) }

        config.reportCategoryId = reportCategoryId
        config.reportRadius = reportRadius
        config.reportMaxPlayers = reportMaxPlayers
        config.reportCooldownMinutes = reportCooldownMinutes
        config.reportHourlyLimit = reportHourlyLimit
        config.reportImageRetentionDays = reportImageRetentionDays
        config.reportScreenshots = reportScreenshots
        config.reportScreenshotStaff = reportScreenshotStaff
        config.internThreadSilentAdd = internThreadSilentAdd
        config.reportNotifyPlayers = reportNotifyPlayers
        ticketSystemConfigService.saveConfig(config)
        auditTrail.reportsSaved(before, config, webUser)
        val pushed = fiveMApiService.reportConfigReload()
        redirectAttributes.addFlashAttribute("success",
            messages.get(if (pushed is FiveMCallResult.Ok) "discord-admin.ticket.reports-saved" else "discord-admin.ticket.reports-saved-later"))
        return TICKET_CONFIG
    }

    /**
     * The button "send message" / "update message": the only way a new ticket message reaches Discord. Updates the
     * existing message, or sends one into the ticket channel when there is none (or it was deleted in Discord).
     */
    @PostMapping("/admin/ticket-config/send-message")
    fun sendMessage(
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!mayManage(webUser)) return NO_PERMISSION

        if (!ticketSystemConfigService.canWriteDiscord()) {
            return flashError(redirectAttributes, messages.get("discord-admin.sending-disabled"))
        }
        try {
            val config = ticketSystemConfigService.getConfig()
            val previous = config?.ticketMessageId ?: 0L
            val outcome = ticketSystemConfigService.sendOrUpdateMessage(ticketCategoryService.getAllSorted())
            when (outcome.result) {
                PanelMessageResult.SENT, PanelMessageResult.UPDATED -> {
                    auditTrail.messageWritten(outcome.result, config?.ticketChannelId ?: 0L, previous, outcome.messageId, webUser)
                    redirectAttributes.addFlashAttribute("success", messages.get(outcome.result.messageKey))
                }
                else -> redirectAttributes.addFlashAttribute("error", messages.get(outcome.result.messageKey))
            }
        } catch (e: Exception) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.send", e.message ?: ""))
        }
        return TICKET_CONFIG
    }

    private fun categoryExists(id: Long) = ticketCategoryService.getAllSorted().any { it.id == id }

    private fun flashError(redirectAttributes: RedirectAttributes, text: String): String {
        redirectAttributes.addFlashAttribute("error", text)
        return TICKET_CONFIG
    }

    companion object {
        private val RADIUS = 5..100
        private val MAX_PLAYERS = 1..25
        private val COOLDOWN_MINUTES = 0..1440
        private val HOURLY_LIMIT = 1..100
        private val IMAGE_RETENTION_DAYS = 1..3650

        /** Message key of the first report limit out of range, or `null`. */
        fun reportLimitError(radius: Int, maxPlayers: Int, cooldownMinutes: Int, hourlyLimit: Int, retentionDays: Int): String? = when {
            radius !in RADIUS -> "discord-admin.ticket.error.radius"
            maxPlayers !in MAX_PLAYERS -> "discord-admin.ticket.error.max-players"
            cooldownMinutes !in COOLDOWN_MINUTES -> "discord-admin.ticket.error.cooldown"
            hourlyLimit !in HOURLY_LIMIT -> "discord-admin.ticket.error.hourly"
            retentionDays !in IMAGE_RETENTION_DAYS -> "discord-admin.ticket.error.retention"
            else -> null
        }
    }
}
