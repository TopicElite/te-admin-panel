package de.topicelite.admin_panel.services.plane

/** Component IDs of the ticket handover. Prefix `ticket_plane_` collides with no other `ticket_` prefix. */
object TicketPlaneIds {
    /** Button on the opening message: `ticket_plane_open_<channelId>`. */
    const val OPEN_PREFIX = "ticket_plane_open_"
    /** Handover modal: `ticket_plane_submit_<channelId>`. */
    const val SUBMIT_PREFIX = "ticket_plane_submit_"
    /** Buttons on the proposal: `ticket_plane_reply_<send|sendclose|edit|discard>_<replyId>`. */
    const val REPLY_PREFIX = "ticket_plane_reply_"
    /** "Edit" modal: `ticket_plane_edit_<replyId>`. */
    const val EDIT_PREFIX = "ticket_plane_edit_"

    /** English base name of the message context menu; German clients see their localization. */
    const val ATTACH_MENU = "Attach to Plane"

    private val REPLY_ACTIONS = setOf("send", "sendclose", "edit", "discard")

    /** `ticket_plane_reply_sendclose_12` → ("sendclose", 12). */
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
