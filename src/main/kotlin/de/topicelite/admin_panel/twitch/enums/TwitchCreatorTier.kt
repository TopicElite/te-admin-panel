package de.topicelite.admin_panel.twitch.enums

/**
 * Creator tier of a streamer, set by the team only, never computed. The weekly stats inform the
 * decision but never change the tier.
 *
 * Nullable on the streamer: "no tier" is the normal state until someone decides. A default would
 * pretend a decision was made.
 *
 * [level] is also the creator code tier in `te_creatorcode` (1–3); the code tier always follows it.
 */
enum class TwitchCreatorTier(val displayName: String, val color: String, val level: Int) {
    CREATOR("Creator", "#94a3b8", 1),
    CREATOR_PLUS("Creator Plus", "#3b82f6", 2),
    CREATOR_ULTRA("Creator Ultra", "#a855f7", 3),
    ;

    companion object {
        /** Creator code tier (`te_creatorcode_codes.tier`) → creator tier. */
        fun ofLevel(level: Int): TwitchCreatorTier? = entries.firstOrNull { it.level == level }
    }
}
