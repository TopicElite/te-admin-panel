package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** State of a mass unban. Stored as text. */
enum class BanMassRevokeStatus(override val labelKey: String) : Translatable {
    /** Running in the background (panel bans + WaveShield calls). */
    RUNNING("mass-unban.status.running"),
    /** Waiting for another attempt because WaveShield was unreachable. */
    RETRY_WAIT("mass-unban.status.retry-wait"),
    DONE("mass-unban.status.done"),
    /** Done, but at least one player is still banned at WaveShield. */
    DONE_WITH_ERRORS("mass-unban.status.done-with-errors"),
    /** Reverted via "undo". */
    UNDONE("mass-unban.status.undone"),
}
