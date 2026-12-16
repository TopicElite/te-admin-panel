package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Was beim Entbannen eines Panel-Banns **bei WaveShield** herauskam.
 *
 * Die Unterscheidung [NOT_FOUND] / [FAILED] stützt sich auf die Antwort von
 * `te_staff:anticheatUnban`: `unbanPlayer` liefert `false`, wenn WaveShield die Ban-ID nicht kennt
 * (Loki 12.11.2026: 33-mal „Unable to find Ban-Id …, this ban does not exist“, jedes Mal schon im
 * WaveShield-Dashboard aufgehoben). Ein echter Fehler kommt als Lua-Fehler (`No such export
 * unbanPlayer` während eines WaveShield-Neustarts) oder als HTTP-Fehler und ist wiederholbar.
 *
 * Name auf den Seiten: `#{${status.labelKey}}` (`user.anticheat-unban.*`, Nutzerakte und Massen-Entbannung).
 */
enum class AntiCheatUnbanStatus(override val labelKey: String, val retryable: Boolean) : Translatable {
    /** WaveShield hat entbannt. */
    OK("user.anticheat-unban.ok", false),
    /** WaveShield kennt die Ban-ID nicht (mehr) — meist schon im Dashboard aufgehoben. */
    NOT_FOUND("user.anticheat-unban.not-found", false),
    /** Nicht angekommen oder abgelehnt. Spieler ist bei WaveShield **weiter gebannt**. */
    FAILED("user.anticheat-unban.failed", true),
    /** Ban hat keine WaveShield-ID (oder ist eine Ban-Evasion-Kopie) — nur das Panel zählt. */
    NO_ID("user.anticheat-unban.no-id", false),
    /** Massen-Entbannung: noch nicht gesendet. */
    PENDING("user.anticheat-unban.pending", false),
}
