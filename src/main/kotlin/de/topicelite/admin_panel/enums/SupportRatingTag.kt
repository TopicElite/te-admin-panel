package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Keywords in the rating form (Discord modal, `CheckboxGroup`). Deliberately a **fixed** list in code
 * instead of a setting, so the statistics stay comparable over time.
 *
 * The enum name is stored (comma-separated in `support_rating.tags`), so never rename, only append.
 * Discord allows at most 10 options per group.
 *
 * [labelKey] is used in the panel and in the bot (there in the system language via `BotTexts`).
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
        /** Reads the stored list; unknown entries (e.g. removed values) are silently dropped. */
        fun parse(raw: String?): List<SupportRatingTag> =
            raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
                .mapNotNull { name -> entries.firstOrNull { it.name == name } }
                .distinct()

        fun join(tags: Collection<SupportRatingTag>): String =
            tags.distinct().sortedBy { it.ordinal }.joinToString(",") { it.name }
    }
}
