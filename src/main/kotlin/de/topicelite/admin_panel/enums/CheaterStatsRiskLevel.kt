package de.topicelite.admin_panel.enums

/**
 * Risk level as CheaterStats returns it in `threadscore.level` and `summary.riskLevel`.
 *
 * The order of the values **is** the ranking: comparisons use `ordinal`. Inserting a value shifts the
 * meaning of every configured threshold, so append new levels at the end or adjust all policies.
 */
enum class CheaterStatsRiskLevel(
    /** German; appears in the hit text (Discord message, ban reason). Pages use [labelKey]. */
    val displayName: String,
    val color: String,
) : de.topicelite.admin_panel.i18n.Translatable {
    LOW("Niedrig", "#22c55e"),
    MEDIUM("Mittel", "#eab308"),
    HIGH("Hoch", "#f97316"),
    CRITICAL("Kritisch", "#dc2626"),
    ;

    override val labelKey: String get() = "cheaterstats.risk." + name.lowercase()

    fun atLeast(other: CheaterStatsRiskLevel): Boolean = this.ordinal >= other.ordinal

    companion object {
        /**
         * Reads the API value case-insensitively (`high`, `HIGH`, `High`).
         *
         * Returns `null` for an **unknown** value instead of falling back to [LOW]; otherwise a new
         * CheaterStats value would silently pass as harmless. `null` means "no statement" and
         * triggers no threshold.
         */
        fun fromApi(raw: String?): CheaterStatsRiskLevel? {
            val value = raw?.trim()?.uppercase() ?: return null
            return entries.firstOrNull { it.name == value }
        }
    }
}
