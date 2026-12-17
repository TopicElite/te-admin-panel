package de.topicelite.admin_panel.enums

/**
 * What happens on a hit. The three consequences are **configured separately**, each with its own
 * thresholds.
 *
 * Separate thresholds per stage (instead of one shared set with a checkbox) make the most obvious
 * setup possible: *reject from one server entry, ban from two*. With a shared set, rejecting without
 * banning would ban at the same count.
 *
 * Ordered by increasing severity. A stage **does not require the previous one**: banning without
 * rejecting makes little sense but is not prevented, since the ban kicks the player anyway.
 */
enum class CheaterStatsActionStage(
    val displayName: String,
    /** Short form for badges in the user file. */
    val shortLabel: String,
) : de.topicelite.admin_panel.i18n.Translatable {
    /**
     * Report only: the player gets in, the team receives a Discord message (so a hit does not sit
     * unnoticed in the database until someone opens the user file).
     */
    WARN(
        "Nur melden",
        "Meldung",
    ),

    /** The connect is rejected, but the player stays unpunished and can get in touch. */
    BLOCK_CONNECT(
        "Beitritt verweigern",
        "Abweisung",
    ),

    /** Permanent security ban, forwarded to the anti-cheat. */
    BAN(
        "Sicherheitsbann",
        "Bann",
    ),
    ;

    /** [displayName] stays German because it appears in Discord messages and logs. */
    override val labelKey: String get() = "user.cs.stage." + name.lowercase().replace('_', '-')

    /** Explanation on the configuration page. */
    val descriptionKey: String get() = "cheaterstats.stage." + name.lowercase().replace('_', '-') + ".description"

    companion object {
        /** Most severe first, so the strictest matching stage wins. */
        val bySeverityDesc: List<CheaterStatsActionStage> get() = listOf(BAN, BLOCK_CONNECT, WARN)
    }
}
