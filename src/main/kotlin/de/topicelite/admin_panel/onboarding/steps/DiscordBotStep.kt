package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.DiscordGatewayStatus
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.onboarding.GuideSettingsForms
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingsService
import net.dv8tion.jda.api.Permission
import org.springframework.stereotype.Component
import org.springframework.ui.Model
import java.util.EnumSet

/**
 * Bot token and server ID, with the steps in the Discord Developer Portal and an invite link, plus the switch
 * "this instance sends to Discord" (DOK-004): a second instance sharing the bot must turn it off before it connects.
 */
@Component
class DiscordBotStep(
    private val gateway: DiscordGateway,
    private val settings: SettingsService,
    private val forms: GuideSettingsForms,
) : SetupGuideStep {
    override val key = KEY
    override val order = 30
    override val docsLink = GuideDocs.link(key)
    override val fragment = "settings/guide-steps :: discordBot"

    override fun status(): StepStatus = when (gateway.status) {
        DiscordGatewayStatus.READY -> StepStatus.done(
            gateway.guild()?.name?.let { UiMessage("guide.step.discord-bot.status.ready-with", it) } ?: UiMessage("guide.step.discord-bot.status.ready")
        )
        DiscordGatewayStatus.FAILED -> StepStatus.problem(
            gateway.failure?.let { UiMessage("guide.step.discord-bot.status.failed", it) } ?: UiMessage("guide.step.discord-bot.status.failed-unknown")
        )
        DiscordGatewayStatus.CONNECTING -> StepStatus.open(UiMessage("guide.step.discord-bot.status.connecting"))
        DiscordGatewayStatus.NOT_CONFIGURED -> StepStatus.open(UiMessage("guide.step.discord-bot.status.not-configured"))
    }

    override fun addTo(model: Model) {
        model.addAttribute("settingsForm", forms.of(SettingCategory.DISCORD, listOf(DiscordSettings.BOT_TOKEN.key, DiscordSettings.GUILD_ID.key, DiscordSettings.SENDS_TO_DISCORD.key)))
        model.addAttribute("discordStatus", gateway.status)
        model.addAttribute("discordFailure", gateway.failure)
        model.addAttribute("discordSince", gateway.since)
        model.addAttribute("discordGuildName", gateway.guild()?.name)
        model.addAttribute("botInviteUrl", inviteUrl())
        model.addAttribute("botPermissions", PERMISSIONS.map { it.getName() })
    }

    /** Needs the application ID; the login uses the same application unless the bot has its own. */
    private fun inviteUrl(): String? {
        val applicationId = settings.find(LoginSettings.DISCORD_CLIENT_ID)?.takeIf { it.isNotBlank() } ?: return null
        val guild = settings.find(DiscordSettings.GUILD_ID)?.takeIf { it.isNotBlank() }
        return "https://discord.com/oauth2/authorize?client_id=$applicationId&scope=bot%20applications.commands" +
            "&permissions=${Permission.getRaw(PERMISSIONS)}" +
            (guild?.let { "&guild_id=$it&disable_guild_select=true" } ?: "")
    }

    companion object {
        const val KEY = "discord-bot"

        /**
         * What the panel does in Discord: channels for voice support and tickets, roles (team, whitelist),
         * bans and timeouts, private threads for tickets and ratings, the audit log for moderation
         * logs, invites for the invite tracker, deleting spam, moving members out of waiting rooms.
         */
        val PERMISSIONS: EnumSet<Permission> = EnumSet.of(
            Permission.VIEW_CHANNEL,
            Permission.MANAGE_CHANNEL,
            Permission.MANAGE_PERMISSIONS,
            Permission.MANAGE_ROLES,
            Permission.MANAGE_SERVER,
            Permission.VIEW_AUDIT_LOGS,
            Permission.BAN_MEMBERS,
            Permission.MODERATE_MEMBERS,
            Permission.MESSAGE_SEND,
            Permission.MESSAGE_SEND_IN_THREADS,
            Permission.CREATE_PUBLIC_THREADS,
            Permission.CREATE_PRIVATE_THREADS,
            Permission.MANAGE_THREADS,
            Permission.MESSAGE_EMBED_LINKS,
            Permission.MESSAGE_ATTACH_FILES,
            Permission.MESSAGE_HISTORY,
            Permission.MESSAGE_MANAGE,
            Permission.MESSAGE_MENTION_EVERYONE,
            Permission.VOICE_CONNECT,
            Permission.VOICE_MOVE_OTHERS,
        )
    }
}
