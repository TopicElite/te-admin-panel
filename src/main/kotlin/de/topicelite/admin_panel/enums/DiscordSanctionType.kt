package de.topicelite.admin_panel.enums

/** Kind of a Discord sanction (`UserDiscordSanction`). Unban / lifting a timeout = `revoked`. */
enum class DiscordSanctionType(val displayName: String) {
    TIMEOUT("Discord-Timeout"),
    BAN("Discord-Bann"),
}
