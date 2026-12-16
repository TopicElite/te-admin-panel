package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicReference

/**
 * Whether the whitelist applies and can be checked. [problem] = nobody can join, with the reason as part of
 * the sentence `settings.whitelist.problem`; `null` = no problem.
 */
enum class WhitelistState(val problem: UiMessage? = null) {
    OFF,
    ACTIVE,
    BOT_NOT_READY(UiMessage("settings.whitelist.reason.bot-not-ready")),
    ROLE_NOT_BOUND(UiMessage("settings.whitelist.reason.role-not-bound")),
    ROLE_MISSING(UiMessage("settings.whitelist.reason.role-missing")),
}

/**
 * Decides from "Whitelist erforderlich" ([DiscordSettings.WHITELIST_REQUIRED]), the role binding and
 * the bot whether players need the whitelist role. Fail-closed: a required whitelist that cannot be
 * checked lets nobody in.
 */
@Component
class WhitelistGate(
    private val settings: SettingsService,
    private val discordBindingService: DiscordBindingService,
    private val discordGateway: DiscordGateway,
) {
    private val log = LoggerFactory.getLogger(WhitelistGate::class.java)
    private val reported = AtomicReference<WhitelistState?>(null)

    fun state(): WhitelistState {
        if (!settings.get(DiscordSettings.WHITELIST_REQUIRED)) return WhitelistState.OFF
        val roleIds = discordBindingService.boundRoles()[RoleBindingPurpose.WHITELISTED].orEmpty()
        if (roleIds.isEmpty()) return WhitelistState.ROLE_NOT_BOUND
        val guild = discordGateway.guild() ?: return WhitelistState.BOT_NOT_READY
        return if (roleIds.any { guild.getRoleById(it) != null }) WhitelistState.ACTIVE else WhitelistState.ROLE_MISSING
    }

    /** [state] for a joining player: a problem is logged once, and again only after it was solved or changed. */
    fun stateForJoin(): WhitelistState {
        val state = state()
        val problem = state.problem != null
        if (reported.getAndSet(state) != state && problem) {
            log.warn("Whitelist required, but not checkable ({}): every join is refused (Settings → Discord)", state.name)
        }
        return state
    }
}
