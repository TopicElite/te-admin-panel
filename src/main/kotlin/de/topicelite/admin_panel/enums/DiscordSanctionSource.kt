package de.topicelite.admin_panel.enums

/** Woher eine Discord-Sanktion stammt. */
enum class DiscordSanctionSource(val displayName: String) {
    /** Über das Admin-Panel ausgelöst. */
    PANEL("Panel"),
    /** Automatisch durch die Spam-Falle (`SpamTrapListener`). */
    SPAM_TRAP("Spam-Falle"),
    /** Direkt in Discord vergeben, über das Audit-Log übernommen (`DiscordModerationListener`). */
    DISCORD("Discord"),
    /**
     * Beim Abgleich nachgetragen: war in Discord aktiv, stand aber nicht im Panel — vergeben, bevor es
     * die Protokollierung gab, oder während der Bot offline war (`DiscordSanctionService.syncAll/syncUser`).
     */
    IMPORT("Nachgetragen"),
}
