package de.topicelite.admin_panel.enums

/**
 * Risiko-Einstufung, wie CheaterStats sie in `threadscore.level` und `summary.riskLevel` liefert.
 *
 * Die Reihenfolge der Werte **ist** die Rangfolge — Vergleiche laufen über `ordinal`. Wer hier
 * einen Wert einschiebt, verschiebt damit die Bedeutung jeder konfigurierten Schwelle. Neue
 * Stufen deshalb nur am Ende anhängen oder alle Policies mit anpassen.
 */
enum class CheaterStatsRiskLevel(
    /** Deutsch, steht im Treffer-Text (Discord-Meldung, Bann-Grund); auf Seiten [labelKey]. */
    val displayName: String,
    val color: String,
) : de.topicelite.admin_panel.i18n.Translatable {
    LOW("Niedrig", "#22c55e"),
    MEDIUM("Mittel", "#eab308"),
    HIGH("Hoch", "#f97316"),
    CRITICAL("Kritisch", "#dc2626"),
    ;

    override val labelKey: String get() = "cheaterstats.risk." + name.lowercase()

    /** `true`, wenn diese Stufe mindestens so hoch ist wie [other]. */
    fun atLeast(other: CheaterStatsRiskLevel): Boolean = this.ordinal >= other.ordinal

    companion object {
        /**
         * Liest den Wert der API, unabhängig von Schreibweise (`high`, `HIGH`, `High`).
         *
         * Gibt bei einem **unbekannten** Wert `null` zurück statt auf [LOW] zu fallen: Ein neuer
         * Wert von CheaterStats würde sonst still als „harmlos" durchgehen. `null` heißt „keine
         * Aussage" und löst damit auch keine Schwelle aus.
         */
        fun fromApi(raw: String?): CheaterStatsRiskLevel? {
            val value = raw?.trim()?.uppercase() ?: return null
            return entries.firstOrNull { it.name == value }
        }
    }
}
