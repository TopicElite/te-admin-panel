package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Woher ein Panel-Ban stammt. **Wird nicht gespeichert**, sondern aus den vorhandenen Spalten
 * abgeleitet (`BanMassRevokeService.classify`): So gilt die Einteilung sofort auch für alle alten
 * Banns, ohne Backfill.
 *
 * Nur [ANTICHEAT], [SECURITY] und [TXADMIN] sind in der Massen-Entbannung wählbar. [STAFF] ist
 * geschützt und taucht dort nur als „wird nicht angefasst“ auf.
 */
enum class BanSource(override val labelKey: String, val massRevocable: Boolean) : Translatable {
    /** Von WaveShield selbst verhängt (Ersteller = Bot, Grund endet auf „Durchgeführt vom AntiCheat“). */
    ANTICHEAT("mass-unban.source.anticheat", true),
    /** Automatischer Sicherheitsbann (Account-Alter, CheaterStats). */
    SECURITY("mass-unban.source.security", true),
    /** Aus txAdmin übernommen. */
    TXADMIN("mass-unban.source.txadmin", true),
    /** Historischer WaveShield-Import („WaveShield Import“). */
    IMPORT("mass-unban.source.import", false),
    /** Ban-Evasion-Kopie — wird immer zusammen mit ihrem Original aufgehoben, nie einzeln gewählt. */
    EVASION_COPY("mass-unban.source.evasion-copy", false),
    /** Von einem Teammitglied im Panel verhängt. Nie Teil einer Massen-Entbannung. */
    STAFF("mass-unban.source.staff", false),
}
