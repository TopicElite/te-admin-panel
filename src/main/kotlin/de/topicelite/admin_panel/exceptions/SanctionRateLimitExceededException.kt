package de.topicelite.admin_panel.exceptions

class SanctionRateLimitExceededException : RuntimeException("Rate-Limit: maximal 5 Sanktionen pro Minute.")
