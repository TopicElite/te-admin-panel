package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * When welcome and auto roles fire. `AFTER_SCREENING` waits until the member accepts the server rules (Membership
 * Screening); a member who is not "pending" on join triggers at once. Name on the page:
 * `discord-admin.trigger.<value>`.
 */
enum class DiscordJoinTrigger : Translatable {
    ON_JOIN,
    AFTER_SCREENING;

    override val labelKey: String get() = "discord-admin.trigger.${name.lowercase().replace('_', '-')}"
}
