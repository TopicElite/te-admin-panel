package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Antwort auf „Problem gelöst?" im Bewertungs-Formular (Discord-Modal). [labelKey] gilt im Panel und im Bot
 * (dort in der Systemsprache über `BotTexts`).
 */
enum class SupportRatingResolution(override val labelKey: String) : Translatable {
    YES("activity.rating-resolution.yes"),
    PARTLY("activity.rating-resolution.partly"),
    NO("activity.rating-resolution.no"),
}
