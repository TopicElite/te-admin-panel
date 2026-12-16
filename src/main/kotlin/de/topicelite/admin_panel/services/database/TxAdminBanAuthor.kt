package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.models.TxAdminBanEvent
import org.slf4j.Logger

internal data class TxAdminAuthorship(val author: User?, val reason: String)

/**
 * Autor und Grund eines Banns aus txAdmin (Perm- und Temp-Ban). Kennt das Panel den txAdmin-Admin
 * nicht, gilt der Bot als Autor, und der txAdmin-Name steht im Grund.
 */
internal fun UserService.txAdminAuthorship(event: TxAdminBanEvent, logLabel: String, logger: Logger): TxAdminAuthorship {
    val author = getUserByTxAdminUserName(event.author)
    if (author != null) return TxAdminAuthorship(author, event.reason ?: "N/A")
    logger.warn("$logLabel: ${event.actionId} | Admin '${event.author}' not found, using SelfUser")
    return TxAdminAuthorship(checkAndGetSelfUser(), "${event.reason ?: "N/A"}\n\nTxAdmin Author: ${event.author ?: "Unknown"}")
}
