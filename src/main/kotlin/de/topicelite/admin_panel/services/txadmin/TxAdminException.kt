package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * A txAdmin failure the panel explains itself: [ui] for the page (language of the request) and the API
 * (English), the exception message is for the log.
 */
class TxAdminException(val ui: UiMessage, message: String) : IllegalStateException(message) {
    companion object {
        /** Text for the page: the own explanation, else the raw message of the cause, else [fallbackKey]. */
        fun uiOf(e: Exception, fallbackKey: String): UiMessage = when {
            e is TxAdminException -> e.ui
            !e.message.isNullOrBlank() -> UiMessage("txadmin.text", e.message)
            else -> UiMessage(fallbackKey)
        }
    }
}
