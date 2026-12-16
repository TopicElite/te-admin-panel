package de.topicelite.admin_panel.services.security

import java.time.LocalDateTime

data class SecurityCheckResult(
    val passed: Boolean,
    val reason: SecurityCheckReason? = null,
    val accountAgeDays: Int? = null,
    val minAgeDays: Int? = null,
    val discordCreatedAt: LocalDateTime? = null,
    val cheaterStatsEntries: Int? = null,
    /** Geht in Ban-Grund und Log; der Text für den Spieler bleibt bewusst vage. */
    val signals: List<CheaterStatsSignal> = emptyList(),
) {
    companion object {
        val PASSED = SecurityCheckResult(passed = true)
    }
}

enum class SecurityCheckReason {
    ACCOUNT_TOO_YOUNG,
    CHEATER_STATS,
    CHEATER_STATS_CACHED,
    CC_API_UNAVAILABLE_NEW_PLAYER
}
