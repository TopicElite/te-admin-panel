package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Stichworte im Bewertungs-Formular (Discord-Modal, `CheckboxGroup`). Bewusst eine **feste**
 * Liste im Code statt einer Einstellung: so bleibt die Auswertung über die Zeit vergleichbar.
 *
 * Gespeichert wird der Enum-Name (kommagetrennt in `support_rating.tags`) — Namen deshalb nie
 * umbenennen, nur neue anhängen. Discord erlaubt höchstens 10 Optionen je Gruppe.
 *
 * [labelKey] gilt im Panel und im Bot (dort in der Systemsprache über `BotTexts`).
 */
enum class SupportRatingTag(val positive: Boolean) : Translatable {
    FRIENDLY(true),
    FAST(true),
    COMPETENT(true),
    CLEAR(true),
    PATIENT(true),
    LONG_WAIT(false),
    UNFRIENDLY(false),
    UNCLEAR(false),
    ;

    override val labelKey: String get() = "activity.rating-tag." + name.lowercase().replace('_', '-')

    companion object {
        /** Liest die gespeicherte Liste; Unbekanntes (z. B. entfernte Werte) fällt still weg. */
        fun parse(raw: String?): List<SupportRatingTag> =
            raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
                .mapNotNull { name -> entries.firstOrNull { it.name == name } }
                .distinct()

        fun join(tags: Collection<SupportRatingTag>): String =
            tags.distinct().sortedBy { it.ordinal }.joinToString(",") { it.name }
    }
}
