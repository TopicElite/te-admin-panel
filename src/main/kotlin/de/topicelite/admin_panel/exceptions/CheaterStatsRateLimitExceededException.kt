package de.topicelite.admin_panel.exceptions

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * Too many manual CheaterStats checks. Unlike sanctions this is not about abuse but about **money**:
 * every check spends tokens of the purchased quota.
 *
 * [userMessage] states the wait time or limit and the token cost; the user file shows it in the
 * user's language (`PanelMessages`).
 */
class CheaterStatsRateLimitExceededException(val userMessage: UiMessage) : RuntimeException(userMessage.toString())
