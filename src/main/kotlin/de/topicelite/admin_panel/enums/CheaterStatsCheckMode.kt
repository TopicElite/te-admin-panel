package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * When a CheaterStats endpoint may be called at all.
 *
 * The stages are deliberately **ascending**: [DISABLED] is the lowest and the default for anything new.
 * An endpoint nobody enabled on purpose never spends tokens and cannot lock anyone out.
 */
enum class CheaterStatsCheckMode : Translatable {
    /** Not available anywhere: no button, no connect call. */
    DISABLED,

    /** Only via the button in the user file. Costs only when someone clicks on purpose. */
    MANUAL_ONLY,

    /**
     * Runs **once**, on a player's very first connect, never automatically afterwards.
     *
     * Meant for endpoints whose answer hardly changes and whose cost would add up on every reconnect.
     * Existing players are **never** checked automatically in this stage, not even retroactively;
     * use the button in the user file for that.
     */
    AUTO_ON_FIRST_CONNECT,

    /** Runs on **every** player connect; the stage that spends tokens continuously. */
    AUTO_ON_CONNECT,
    ;

    override val labelKey: String get() = "cheaterstats.mode." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"

    /** Whether this mode may fire in the connect path at all (whether it does *this time*: [firstConnectOnly]). */
    val runsOnConnect: Boolean get() = this == AUTO_ON_CONNECT || this == AUTO_ON_FIRST_CONNECT

    /** Runs only on the very first connect; `CheaterStatsPolicyService` checks that extra condition. */
    val firstConnectOnly: Boolean get() = this == AUTO_ON_FIRST_CONNECT

    val runsManually: Boolean get() = this != DISABLED
}
