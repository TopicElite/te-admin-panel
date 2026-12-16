package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.enums.DiscordLogCategory
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.services.ChannelPurpose
import de.topicelite.admin_panel.discord.services.DiscordGuildOptionsService
import de.topicelite.admin_panel.discord.services.DiscordLogConfigService
import de.topicelite.admin_panel.discord.services.DiscordLogEventRow
import de.topicelite.admin_panel.discord.services.DiscordLogService
import de.topicelite.admin_panel.discord.services.DiscordOption
import de.topicelite.admin_panel.discord.services.DiscordRoleCheckService
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.utils.logger
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Konfiguration der Discord-Logs (`/admin/discord/logs`): globale Einstellungen, eine Zeile je
 * [DiscordLogEventType], Prüfung der Bot-Rechte und ein Test-Eintrag.
 *
 * Eigenes Recht `canManageDiscordLogs` — getrennt von der Discord-Community, weil die Log-Kanäle
 * gelöschte Nachrichteninhalte erhalten. Auf Dev wird nur gespeichert (Dev-Datenbank); der Dev-Bot
 * loggt nicht und sendet auch keinen Test-Eintrag.
 */
@Controller
class DiscordLogConfigController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val discordGateway: DiscordGateway,
    private val logConfigService: DiscordLogConfigService,
    private val guildOptionsService: DiscordGuildOptionsService,
    private val roleCheckService: DiscordRoleCheckService,
    private val discordLogService: DiscordLogService,
    private val messages: PanelMessages,
) {
    private val logger = logger()

    private fun canManage(webUser: WebUser) =
        webUser.administrator || webUser.permissions.canManageDiscordLogs

    @GetMapping("/admin/discord/logs")
    fun view(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        val config = logConfigService.get()
        val rows = logConfigService.eventRows()

        // Gruppiert in Deklarationsreihenfolge der Enums — Kategorien ohne Ereignis fallen weg.
        val byCategory = rows.groupBy { it.type.category }
        val eventGroups: List<Pair<DiscordLogCategory, List<DiscordLogEventRow>>> =
            DiscordLogCategory.entries.mapNotNull { cat -> byCategory[cat]?.let { cat to it } }

        // Discord-Daten können fehlen (Bot nicht verbunden) — die Seite rendert dann trotzdem.
        val channels = safe("Textkanäle") { guildOptionsService.textChannels() } ?: emptyList()
        val categories = safe("Kategorien") { guildOptionsService.categories() } ?: emptyList()
        val roles = safe("Rollen") { guildOptionsService.roles() } ?: emptyList()
        val channelNames = safe("Kanalnamen") { guildOptionsService.channelNames() } ?: emptyMap()
        val roleOptions = roles.map { DiscordOption(it.id, it.name) }

        // Gespeicherte, in Discord inzwischen gelöschte IDs bleiben als Option stehen —
        // sonst würfe das nächste Speichern sie stillschweigend aus der Konfiguration.
        val eventChannelIds = rows.map { it.channelId }.filter { it != 0L } + config.defaultChannelId
        val logChannelOptions = withMissing(channels, eventChannelIds, "discord-admin.unknown-channel")
        val ignoredChannelOptions = withMissing(channels, config.ignoredChannelIds, "discord-admin.unknown-channel")
        val ignoredCategoryOptions = withMissing(categories, config.ignoredCategoryIds, "discord-admin.unknown-category")
        val ignoredRoleOptions = withMissing(roleOptions, config.ignoredRoleIds, "discord-admin.unknown-role")

        val botIssues = (safe("Bot-Rechte") {
            roleCheckService.botIssues(needAuditLog = true, needInvites = true)
        } ?: listOf(UiMessage("discord-admin.bot-issue.unchecked"))).map { messages.get(it) }

        val checkedChannelIds = (listOf(config.defaultChannelId) + rows.map { it.channelId })
            .filter { it != 0L }
            .distinct()
        val channelIssues: Map<Long, List<String>> = checkedChannelIds.associateWith { id ->
            (safe("Kanal $id") { roleCheckService.checkChannel(id, ChannelPurpose.LOG) }
                ?: listOf(UiMessage("discord-admin.logs.channel-unchecked"))).map { messages.get(it) }
        }
        val channelIssuesFound = channelIssues.values.any { it.isNotEmpty() }

        model.addAttribute("webUser", webUser)
        model.addAttribute("sendsToDiscord", discordGateway.sendsToDiscord())
        model.addAttribute("config", config)
        model.addAttribute("eventGroups", eventGroups)
        model.addAttribute("channels", channels)
        model.addAttribute("categories", categories)
        model.addAttribute("roles", roles)
        model.addAttribute("channelNames", channelNames)
        model.addAttribute("logChannelOptions", logChannelOptions)
        model.addAttribute("ignoredChannelOptions", ignoredChannelOptions)
        model.addAttribute("ignoredCategoryOptions", ignoredCategoryOptions)
        model.addAttribute("ignoredRoleOptions", ignoredRoleOptions)
        model.addAttribute("botIssues", botIssues)
        model.addAttribute("channelIssues", channelIssues)
        model.addAttribute("channelIssuesFound", channelIssuesFound)
        model.addAttribute("defaultChannelLabel", channelNames[config.defaultChannelId])
        return "admin/discord-logs"
    }

    @PostMapping("/admin/discord/logs/save")
    fun saveGlobal(
        @RequestParam(defaultValue = "false") enabled: Boolean,
        @RequestParam(defaultValue = "0") defaultChannelId: Long,
        @RequestParam(defaultValue = "false") ignoreBots: Boolean,
        @RequestParam(required = false) ignoredChannelIds: List<Long>?,
        @RequestParam(required = false) ignoredCategoryIds: List<Long>?,
        @RequestParam(required = false) ignoredRoleIds: List<Long>?,
        @RequestParam(defaultValue = "false") messageCacheEnabled: Boolean,
        @RequestParam(defaultValue = "7") messageCacheRetentionDays: Int,
        @RequestParam(defaultValue = "false") resolveDeleteActor: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        try {
            val config = logConfigService.get()
            config.enabled = enabled
            config.defaultChannelId = defaultChannelId
            config.ignoreBots = ignoreBots
            config.ignoredChannelIds.clear()
            config.ignoredChannelIds.addAll(ignoredChannelIds.orEmpty().filter { it != 0L })
            config.ignoredCategoryIds.clear()
            config.ignoredCategoryIds.addAll(ignoredCategoryIds.orEmpty().filter { it != 0L })
            config.ignoredRoleIds.clear()
            config.ignoredRoleIds.addAll(ignoredRoleIds.orEmpty().filter { it != 0L })
            config.messageCacheEnabled = messageCacheEnabled
            config.messageCacheRetentionDays = messageCacheRetentionDays.coerceIn(1, 30)
            config.resolveDeleteActor = resolveDeleteActor
            logConfigService.save(config, webUser.user.username)

            val text = when {
                enabled && defaultChannelId == 0L -> messages.get("discord-admin.logs.saved-no-default")
                !enabled -> messages.get("discord-admin.logs.saved-off")
                else -> messages.get("discord-admin.logs.saved")
            }
            redirectAttributes.addFlashAttribute("success", text)
        } catch (e: Exception) {
            logger.warn("Could not save Discord log settings: {}", e.message, e)
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.error.save", e.message ?: ""))
        }
        return "redirect:/admin/discord/logs"
    }

    @PostMapping("/admin/discord/logs/events/save")
    fun saveEvents(
        @RequestParam params: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        try {
            val rows = DiscordLogEventType.entries.map { t ->
                DiscordLogEventRow(
                    type = t,
                    enabled = params.containsKey("enabled_${t.name}"),
                    channelId = params["channel_${t.name}"]?.toLongOrNull() ?: 0L,
                    includeOwnBot = params.containsKey("ownBot_${t.name}"),
                )
            }
            logConfigService.saveEventRows(rows)
            val active = rows.count { it.enabled }
            redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.logs.events-saved", active, rows.size))
        } catch (e: Exception) {
            logger.warn("Could not save Discord log events: {}", e.message, e)
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.logs.error.events", e.message ?: ""))
        }
        return "redirect:/admin/discord/logs"
    }

    @PostMapping("/admin/discord/logs/test")
    fun sendTest(
        @RequestParam(defaultValue = "0") channelId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION

        if (!discordGateway.sendsToDiscord()) {
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.sending-disabled"))
            return "redirect:/admin/discord/logs"
        }

        try {
            val target = if (channelId != 0L) channelId else logConfigService.get().defaultChannelId
            if (target == 0L) {
                redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.logs.error.no-channel"))
                return "redirect:/admin/discord/logs"
            }
            val error = discordLogService.sendTest(target, webUser.user.username)
            if (error == null) {
                redirectAttributes.addFlashAttribute("success", messages.get("discord-admin.logs.test-sent"))
            } else {
                redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.logs.error.test-not-sent", error))
            }
        } catch (e: Exception) {
            logger.warn("Discord log test failed: {}", e.message, e)
            redirectAttributes.addFlashAttribute("error", messages.get("discord-admin.logs.error.test-failed", e.message ?: ""))
        }
        return "redirect:/admin/discord/logs"
    }

    /**
     * Hängt gespeicherte IDs an, die in Discord nicht mehr existieren, damit sie sichtbar bleiben.
     * [labelKey] ist der Text „Unbekannt… ({0})“.
     */
    private fun withMissing(options: List<DiscordOption>, selected: Collection<Long>, labelKey: String): List<DiscordOption> {
        val known = options.map { it.id }.toSet()
        val missing = selected.filter { it != 0L && it !in known }.distinct()
            .map { DiscordOption(it, messages.get(UiMessage(labelKey, it.toString()))) }
        return options + missing
    }

    /** Discord-Abfragen dürfen die Seite nie mit 500 abbrechen. */
    private fun <T> safe(what: String, block: () -> T): T? =
        try {
            block()
        } catch (e: Exception) {
            logger.warn("Discord logs page: {} not available: {}", what, e.message)
            null
        }
}
