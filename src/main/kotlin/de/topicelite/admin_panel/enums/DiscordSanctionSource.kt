package de.topicelite.admin_panel.enums

/** Where a Discord sanction comes from. */
enum class DiscordSanctionSource(val displayName: String) {
    /** Issued from the admin panel. */
    PANEL("Panel"),
    /** Automatically by the spam trap (`SpamTrapListener`). */
    SPAM_TRAP("Spam-Falle"),
    /** Issued directly in Discord, taken over from the audit log (`DiscordModerationListener`). */
    DISCORD("Discord"),
    /**
     * Added during sync: active in Discord but missing in the panel, e.g. issued while the bot was
     * offline (`DiscordSanctionService.syncAll/syncUser`).
     */
    IMPORT("Nachgetragen"),
}
