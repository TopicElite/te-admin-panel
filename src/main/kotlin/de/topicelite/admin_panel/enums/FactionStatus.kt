package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Phase of a faction. **Changed only via the action buttons**, never as a free field; the allowed
 * transitions are fixed:
 *
 * ```
 * DRAFT      ──[start test phase]───────▶ TEST_PHASE
 * TEST_PHASE ──[end test phase early]───▶ ACTIVE
 * ACTIVE     ──[pause]──────────────────▶ PAUSED
 *            ──[dissolve]───────────────▶ DISSOLVED
 * PAUSED     ──[reactivate]─────────────▶ ACTIVE
 *            ──[dissolve]───────────────▶ DISSOLVED
 * DISSOLVED  ──[reactivate]─────────────▶ ACTIVE
 * ```
 *
 * The status is **stored explicitly and never advanced automatically**: an expired test phase is a
 * decision for the team, not an automatism. The UI only shows a hint.
 *
 * [displayName] stays German because it is written to the faction log (`FactionAuditEntry`);
 * stored values are not translated.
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
     * Transitions allowed from here; drives the buttons and the server-side check. Without the test phase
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
