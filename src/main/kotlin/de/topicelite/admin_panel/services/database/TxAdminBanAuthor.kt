package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.models.TxAdminBanEvent
import org.slf4j.Logger

internal data class TxAdminAuthorship(val author: User?, val reason: String)

/**
 * Author and reason of a txAdmin ban (permanent or temporary). If the panel does not know the txAdmin
 * admin, the bot becomes the author and the txAdmin name goes into the reason.
 */
internal fun UserService.txAdminAuthorship(event: TxAdminBanEvent, logLabel: String, logger: Logger): TxAdminAuthorship {
    val author = getUserByTxAdminUserName(event.author)
    if (author != null) return TxAdminAuthorship(author, event.reason ?: "N/A")
    logger.warn("$logLabel: ${event.actionId} | Admin '${event.author}' not found, using SelfUser")
    return TxAdminAuthorship(checkAndGetSelfUser(), "${event.reason ?: "N/A"}\n\nTxAdmin Author: ${event.author ?: "Unknown"}")
}
