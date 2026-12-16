package de.topicelite.admin_panel.exceptions

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * Zu viele manuelle CheaterStats-Prüfungen. Anders als bei den Sanktionen geht es hier nicht um
 * Missbrauch, sondern um **Geld**: jede Prüfung verbraucht Tokens des gekauften Kontingents.
 *
 * [userMessage] nennt Wartezeit bzw. Grenze und die Token-Kosten; die Nutzerakte zeigt sie in der
 * Sprache des Nutzers (`PanelMessages`).
 */
class CheaterStatsRateLimitExceededException(val userMessage: UiMessage) : RuntimeException(userMessage.toString())
