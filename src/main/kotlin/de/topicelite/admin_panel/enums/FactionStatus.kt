package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Phase einer Fraktion. **Nur über die Aktions-Buttons änderbar**, nicht als freies Feld —
 * die erlaubten Übergänge sind fachlich vorgegeben:
 *
 * ```
 * DRAFT      ──[Testphase starten]──────────▶ TEST_PHASE
 * TEST_PHASE  ──[Testphase vorzeitig beenden]▶ ACTIVE
 * ACTIVE      ──[Pausieren]─────────────────▶ PAUSED
 *            ──[Auflösen]──────────────────▶ DISSOLVED
 * PAUSED   ──[Wieder aktiv]──────────────▶ ACTIVE
 *            ──[Auflösen]──────────────────▶ DISSOLVED
 * DISSOLVED ──[Reaktivieren]──────────────▶ ACTIVE
 * ```
 *
 * Der Status wird **explizit gespeichert und nie automatisch weitergedreht**: eine abgelaufene
 * Testphase ist eine Entscheidungsvorlage fürs Team, kein Automatismus. Die UI zeigt dann nur
 * einen Hinweis.
 *
 * Name im Panel über [labelKey]; [displayName] bleibt deutsch, weil er so ins Fraktions-Protokoll
 * (`FactionAuditEntry`) geschrieben wird — gespeicherte Werte werden nicht übersetzt.
 */
enum class FactionStatus(val displayName: String, val color: String) : Translatable {
    DRAFT("Entwurf", "#94a3b8"),
    TEST_PHASE("Testphase", "#3b82f6"),
    ACTIVE("Aktiv", "#34d399"),
    PAUSED("Pausiert", "#f59e0b"),
    DISSOLVED("Aufgelöst", "#ef4444"),
    ;

    override val labelKey: String get() = "faction.status.${name.lowercase().replace('_', '-')}"

    /**
     * Übergänge, die von hier aus erlaubt sind — Grundlage der Buttons und der Server-Prüfung. Without the test phase
     * (setting `factions.trial` off) a draft goes straight to [ACTIVE] instead.
     */
    fun allows(target: FactionStatus, trial: Boolean = true): Boolean = when (this) {
        DRAFT -> if (trial) target == TEST_PHASE else target == ACTIVE
        TEST_PHASE -> target == ACTIVE
        ACTIVE -> target == PAUSED || target == DISSOLVED
        PAUSED -> target == ACTIVE || target == DISSOLVED
        DISSOLVED -> target == ACTIVE
    }
}
