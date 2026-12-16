package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.twitch.enums.TwitchCreatorTier
import de.topicelite.admin_panel.twitch.enums.TwitchStreamStatus
import de.topicelite.admin_panel.twitch.services.StreamerExtensions
import de.topicelite.admin_panel.twitch.services.TwitchHelixService
import de.topicelite.admin_panel.twitch.services.TwitchNotifyConfigService
import de.topicelite.admin_panel.twitch.services.TwitchStateService
import de.topicelite.admin_panel.twitch.services.TwitchStreamerService
import net.dv8tion.jda.api.entities.Guild
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Twitch overview `/twitch`: live table, its 15 s refresh and the notification config. One streamer's page and
 * the streamer writes are in [TwitchStreamerController] (`docs/integrations.md`).
 */
@Controller
class TwitchController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val configService: TwitchNotifyConfigService,
    private val streamerService: TwitchStreamerService,
    private val stateService: TwitchStateService,
    private val helixService: TwitchHelixService,
    private val discordGateway: DiscordGateway,
    private val extensions: StreamerExtensions,
    private val panelMessages: PanelMessages,
) {
    private val rights = TwitchRights(extensions)

    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    @GetMapping("/twitch")
    fun index(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canView(webUser)) return NO_PERMISSION

        model.addAttribute("webUser", webUser)
        val rows = buildRows()
        model.addAttribute("streamers", rows)
        model.addAttribute("extraColumns", extraColumns(rows, webUser))
        model.addAttribute("canManageStreamers", rights.canManageStreamers(webUser))
        model.addAttribute("canManageConfig", rights.canManageConfig(webUser))
        model.addAttribute("twitchAvailable", helixService.available)
        model.addAttribute("tiers", TwitchCreatorTier.entries)
        // The config tab is filled on the server, not only hidden by th:if.
        if (rights.canManageConfig(webUser)) addConfig(model)
        return "twitch/overview"
    }

    /** Columns of the script modules, one query each; not part of the 15 s refresh. */
    private fun extraColumns(rows: List<StreamerRow>, webUser: WebUser): List<Any> {
        val discordIds = rows.mapNotNull { it.discordId }
        return extensions.active().mapNotNull {
            runCatching { it.overviewColumn(discordIds, webUser) }.getOrNull()
        }
    }

    private fun addConfig(model: Model) {
        model.addAttribute("config", configService.getConfig())
        model.addAttribute(
            "discordTextChannels",
            guild.textChannels.filterNot { it.isObfuscated }.sortedBy { it.position }
                .map { DiscordSelectOption(it.idLong, "#${it.name}") },
        )
        model.addAttribute(
            "discordRoles",
            guild.roles.filter { !it.isPublicRole }.sortedByDescending { it.position }
                .map { DiscordSelectOption(it.idLong, it.name) },
        )
    }

    @GetMapping("/twitch/api/status")
    @ResponseBody
    fun status(authentication: Authentication): List<StreamerRow> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canView(webUser)) return emptyList()
        return buildRows()
    }

    private fun buildRows(): List<StreamerRow> {
        val statesByStreamerId = stateService.findAllWithStreamer()
            .mapNotNull { state -> state.streamer.id?.let { it to state } }
            .toMap()

        return streamerService.getAll().map { streamer ->
            val state = streamer.id?.let { statesByStreamerId[it] }
            val status = state?.status ?: TwitchStreamStatus.OFFLINE
            StreamerRow(
                id = streamer.id ?: 0L,
                loginName = streamer.loginName,
                displayName = streamer.displayName.ifBlank { streamer.loginName },
                profileImageUrl = streamer.profileImageUrl,
                enabled = streamer.enabled,
                note = streamer.note,
                tierLabel = streamer.tier?.displayName,
                tierColor = streamer.tier?.color,
                discordName = streamer.user?.username,
                discordId = streamer.user?.discordIdLong?.toString(),
                status = status,
                statusLabel = panelMessages.get(status.labelKey),
                currentTitle = state?.currentTitle.orEmpty(),
                currentGame = state?.currentGame.orEmpty(),
                viewerCount = state?.viewerCount ?: 0,
            )
        }
    }

    @PostMapping("/twitch/config")
    fun saveConfig(
        @RequestParam(defaultValue = "0") notifyChannelIdLong: Long,
        @RequestParam(defaultValue = "0") pingRoleIdLong: Long,
        @RequestParam(defaultValue = "") messageTemplate: String,
        @RequestParam(defaultValue = "") titleWhitelist: String,
        @RequestParam(defaultValue = "false") titleWhitelistEnabled: Boolean,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!rights.canManageConfig(webUser)) return NO_PERMISSION

        val config = configService.getConfig()
        config.notifyChannelIdLong = notifyChannelIdLong
        config.pingRoleIdLong = pingRoleIdLong
        config.messageTemplate = messageTemplate.ifBlank { DEFAULT_MESSAGE }
        config.titleWhitelist = titleWhitelist.split(",", "\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableSet()
        config.titleWhitelistEnabled = titleWhitelistEnabled
        config.enabled = enabled
        configService.save(config)

        redirectAttributes.addFlashAttribute("success", panelMessages.get("twitch.config-saved"))
        return "redirect:/twitch"
    }

    companion object {
        private const val DEFAULT_MESSAGE = "🔴 **{displayName}** ist live!"
    }
}
