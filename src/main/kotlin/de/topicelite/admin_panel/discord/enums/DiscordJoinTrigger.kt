package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Wann Begrüßung bzw. Auto-Rollen greifen. `AFTER_SCREENING` wartet auf das Bestätigen der
 * Server-Regeln (Membership Screening) — ist das Mitglied beim Beitritt gar nicht „pending",
 * wird sofort ausgelöst. Name auf der Seite: `discord-admin.trigger.<wert>`.
 */
enum class DiscordJoinTrigger : Translatable {
    ON_JOIN,
    AFTER_SCREENING;

    override val labelKey: String get() = "discord-admin.trigger.${name.lowercase().replace('_', '-')}"
}
