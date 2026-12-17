package de.topicelite.admin_panel.services.plane

import net.dv8tion.jda.api.entities.Member

/** Input from the "hand over to Plane" modal. [targetKey] = existing item, otherwise a new one. */
data class TicketHandoverInput(
    val ticketId: Long,
    val projectKey: String?,
    val title: String,
    val summary: String,
    val targetKey: String?,
    val takeScreenshots: Boolean,
    val actor: Member,
)

sealed interface TicketHandoverResult {
    data class Linked(
        val issueKey: String,
        val url: String,
        val created: Boolean,
        val ticketCount: Long,
        val attachmentsUploaded: Int,
        val notTransferred: List<String>,
        val authorLinked: Boolean,
    ) : TicketHandoverResult

    data class AlreadyLinked(val issueKey: String, val url: String) : TicketHandoverResult
    data class Failed(val reason: String) : TicketHandoverResult
}
