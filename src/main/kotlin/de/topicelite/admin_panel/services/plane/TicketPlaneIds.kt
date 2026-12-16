package de.topicelite.admin_panel.services.plane

/** Komponenten-IDs der Ticket-Übergabe. Präfix `ticket_plane_` kollidiert mit keinem anderen `ticket_`-Präfix. */
object TicketPlaneIds {
    /** Knopf an der Eröffnungsnachricht: `ticket_plane_open_<channelId>`. */
    const val OPEN_PREFIX = "ticket_plane_open_"
    /** Modal der Übergabe: `ticket_plane_submit_<channelId>`. */
    const val SUBMIT_PREFIX = "ticket_plane_submit_"
    /** Knöpfe am Vorschlag: `ticket_plane_reply_<send|sendclose|edit|discard>_<replyId>`. */
    const val REPLY_PREFIX = "ticket_plane_reply_"
    /** Modal „Bearbeiten“: `ticket_plane_edit_<replyId>`. */
    const val EDIT_PREFIX = "ticket_plane_edit_"

    /** English base name of the message context menu; German clients see their localization. */
    const val ATTACH_MENU = "Attach to Plane"

    private val REPLY_ACTIONS = setOf("send", "sendclose", "edit", "discard")

    /** `ticket_plane_reply_sendclose_12` → („sendclose“, 12). */
    fun parseReply(id: String): Pair<String, Long>? {
        if (!id.startsWith(REPLY_PREFIX)) return null
        val rest = id.removePrefix(REPLY_PREFIX)
        val action = rest.substringBefore('_', "")
        val replyId = rest.substringAfter('_', "").toLongOrNull() ?: return null
        return if (action in REPLY_ACTIONS) action to replyId else null
    }

    fun suffixId(id: String, prefix: String): Long? =
        if (id.startsWith(prefix)) id.removePrefix(prefix).toLongOrNull() else null
}
