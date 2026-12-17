package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Answer to "problem solved?" in the rating form (Discord modal). [labelKey] is used in the panel and
 * in the bot (there in the system language via `BotTexts`).
 */
enum class SupportRatingResolution(override val labelKey: String) : Translatable {
    YES("activity.rating-resolution.yes"),
    PARTLY("activity.rating-resolution.partly"),
    NO("activity.rating-resolution.no"),
}
