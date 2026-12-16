package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** Stand einer Massen-Entbannung. Als Text gespeichert. */
enum class BanMassRevokeStatus(override val labelKey: String) : Translatable {
    /** Läuft im Hintergrund (Panel-Sperren + WaveShield-Aufrufe). */
    RUNNING("mass-unban.status.running"),
    /** Wartet auf einen erneuten Versuch, weil WaveShield nicht erreichbar war. */
    RETRY_WAIT("mass-unban.status.retry-wait"),
    DONE("mass-unban.status.done"),
    /** Fertig, aber mindestens ein Spieler ist bei WaveShield noch gebannt. */
    DONE_WITH_ERRORS("mass-unban.status.done-with-errors"),
    /** Per „Rückgängig“ zurückgenommen. */
    UNDONE("mass-unban.status.undone"),
}
