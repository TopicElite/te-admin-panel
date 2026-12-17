package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * How several triggering endpoints combine into **one** ban decision.
 *
 * With only one armed endpoint all three modes are equivalent; they matter once several sources
 * have a say ("ban only if two independent sources trigger" vs. "one is enough").
 */
enum class CheaterStatsBanTriggerMode : Translatable {
    /** Default: a single signal is enough. */
    ANY_SIGNAL,

    /** At least `minSignalCount` endpoints must trigger. */
    MIN_SIGNAL_COUNT,

    /** All armed auto-ban endpoints must trigger; very conservative. */
    ALL_SIGNALS,
    ;

    override val labelKey: String get() = "cheaterstats.ban-trigger." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"
}
