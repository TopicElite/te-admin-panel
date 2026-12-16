package de.topicelite.admin_panel.enums

/** Art einer Discord-Sanktion (`UserDiscordSanction`). Entbannen/Timeout aufheben = `revoked`. */
enum class DiscordSanctionType(val displayName: String) {
    TIMEOUT("Discord-Timeout"),
    BAN("Discord-Bann"),
}
