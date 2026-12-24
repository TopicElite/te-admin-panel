package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.utils.HexColor
import org.springframework.stereotype.Component

/** A team role as shown in the panel: name, colour and position straight from Discord. */
data class TeamRoleView(val id: Long, val displayName: String, val color: String, val position: Int)

/**
 * Turns stored team role IDs (`WebUser.discordRoles`) into badges. The hierarchy is the role
 * position in Discord (highest first), the colour the role colour. Without bot, or for a role
 * deleted in Discord, the badge shows the ID in grey.
 *
 * Used from templates as `${@discordTeamRoles.of(wu.discordRoles)}`.
 */
@Component("discordTeamRoles")
class DiscordTeamRoles(private val gateway: DiscordGateway, private val messages: PanelMessages) {

    fun of(roleIds: Collection<Long>?): List<TeamRoleView> {
        if (roleIds.isNullOrEmpty()) return emptyList()
        val guild = gateway.guild()
        return roleIds.map { id ->
            val role = guild?.getRoleById(id)
            if (role == null) {
                TeamRoleView(id, messages.get("team.role.unknown", id.toString()), DEFAULT_COLOR, -1)
            } else {
                val colors = role.colors
                val color = if (colors.isDefault) DEFAULT_COLOR else HexColor.of(colors.primaryRaw)
                TeamRoleView(id, role.name, color, role.positionRaw)
            }
        }.sortedWith(compareByDescending<TeamRoleView> { it.position }.thenBy { it.id })
    }

    companion object {
        /** Discord's colour for roles without colour. */
        const val DEFAULT_COLOR = "#99AAB5"
    }
}
