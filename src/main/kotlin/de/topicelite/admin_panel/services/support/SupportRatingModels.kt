package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.enums.SupportRatingResolution
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.enums.SupportRatingTag
import java.time.LocalDateTime

/** Average stars and number of ratings of a staff member in a period. */
data class RatingAverage(val average: Double, val count: Int)

/** A participating staff member in the view; `webUserId` is `null` if there is no WebUser (any more). */
data class RatingSupporterRef(val name: String, val webUserId: Long?)

data class SupportRatingRow(
    val rating: SupportRating,
    /** Whether the player has a user record; only then is the name linked. */
    val playerKnown: Boolean,
    val supporters: List<RatingSupporterRef>,
    /** Tags from the form, read from `SupportRating.tags`. */
    val tags: List<SupportRatingTag> = emptyList(),
)

data class SupportRatingTagCount(val tag: SupportRatingTag, val count: Int)

/** Headline figures of the ratings page. */
data class SupportRatingOverview(
    val average: Double?,
    val count: Long,
    /** Requests in the period (rated, declined, expired, open). */
    val requested: Long,
    /** Of those, with stars. */
    val answered: Long,
    /** Ratings (matching the filter) whose form was submitted; denominator for "problem solved?". */
    val withDetails: Int = 0,
    /** "Problem solved?": always all three keys in enum order. */
    val resolutionCounts: Map<SupportRatingResolution, Int> = SupportRatingResolution.entries.associateWith { 0 },
    /** Chosen tags, most frequent first; never chosen ones are absent. */
    val tagCounts: List<SupportRatingTagCount> = emptyList(),
) {
    /** Share of "yes" among submitted forms in percent; `null` without any form. */
    val resolvedPercent: Int?
        get() = if (withDetails == 0) null else (resolutionCounts[SupportRatingResolution.YES] ?: 0) * 100 / withDetails
}

/** Summary for the WebUser tab: over all time, not per week. */
data class SupporterRatingSummary(
    val average: Double?,
    val count: Int,
    /** Keys 5 to 1 (descending), value = count. Always all five keys. */
    val distribution: Map<Int, Int>,
)

/** Filter of the ratings page. `null` = unrestricted. */
data class SupportRatingFilter(
    val supporterDiscordIdLong: Long? = null,
    val stars: Int? = null,
    val from: LocalDateTime? = null,
    val to: LocalDateTime? = null,
    val withComment: Boolean = false,
    val source: SupportRatingSource? = null,
)
