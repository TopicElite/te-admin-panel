package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Wie mehrere anschlagende Endpunkte zu **einer** Ban-Entscheidung zusammengeführt werden.
 *
 * Solange nur ein Endpunkt scharf ist, sind alle drei Modi gleichbedeutend. Interessant werden
 * sie, sobald mehrere Quellen mitreden — dann ist „bannen nur, wenn zwei unabhängige Quellen
 * anschlagen" eine ganz andere Fahrweise als „einer reicht".
 *
 * Name und Erklärung auf der Konfigurationsseite: `cheaterstats.ban-trigger.<wert>` und `….description`.
 */
enum class CheaterStatsBanTriggerMode : Translatable {
    /** Default und bisheriges Verhalten: ein einziges Signal genügt. */
    ANY_SIGNAL,

    /** Mindestens `minSignalCount` Endpunkte müssen anschlagen. */
    MIN_SIGNAL_COUNT,

    /** Alle scharf geschalteten Auto-Ban-Endpunkte müssen anschlagen — sehr konservativ. */
    ALL_SIGNALS,
    ;

    override val labelKey: String get() = "cheaterstats.ban-trigger." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"
}
