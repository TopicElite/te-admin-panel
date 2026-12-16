package de.topicelite.admin_panel.discord.enums

import de.topicelite.admin_panel.i18n.Translatable

/** State of a ticket. The name is stored; on panel pages it shows as [labelKey]. */
enum class TicketStatus : Translatable {
    OPENED, AUTOCLOSE, CLOSEREQUEST, CLOSED, DELETED;

    override val labelKey: String get() = "activity.ticket-status." + name.lowercase()
}
