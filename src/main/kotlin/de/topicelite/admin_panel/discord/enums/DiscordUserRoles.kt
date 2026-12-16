package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose

/**
 * Player roles the panel mirrors into `User.userRoles` (stored by position). Which Discord role stands
 * for each one is a role binding ([purpose], Settings → Discord); [color] is only the badge colour.
 */
enum class DiscordUserRoles(val displayName: String, val purpose: RoleBindingPurpose, val color: String) {
    WHITELISTED("Whitelisted", RoleBindingPurpose.WHITELISTED, "#22c55e"),
    STREAMER("Streamer", RoleBindingPurpose.STREAMER, "#f472b6"),
    DONATOR("Donator", RoleBindingPurpose.DONATOR, "#a635da"),
}
