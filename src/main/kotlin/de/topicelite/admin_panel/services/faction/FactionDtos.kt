package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.enums.AllianceStatus
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.enums.AnnouncementKind
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.enums.FactionType
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.EmsDeathStage
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Eine abgelehnte Fraktions-Aktion. [problem] zeigt `FactionWrites` (Fraktions-Controller) in der Sprache des Nutzers;
 * die Exception-Nachricht ist nur der Schlüssel (für Logs).
 */
class FactionException(val problem: UiMessage) : IllegalArgumentException(problem.toString())

/**
 * Template-Modelle der Fraktionsverwaltung.
 *
 * `spring.jpa.open-in-view=false` — es darf **nie** ein Entity ins Model wandern, sonst kippt
 * jeder Lazy-Zugriff im Template in eine `LazyInitializationException`. Sämtliches Mapping
 * passiert innerhalb der Service-Transaktion.
 *
 * Ebenso werden hier alle abgeleiteten Werte (Restlaufzeiten, „abgelaufen", laufende Warn-Nummer)
 * *einmal im Service* berechnet — nicht im Template und nicht in der DB.
 */

data class FactionListItemDto(
    val id: Long,
    val name: String,
    val shortName: String?,
    val type: FactionType,
    val status: FactionStatus,
    val color: String,
    val jobName: String?,
    val jobLabel: String?,
    /** `null` = keine Job-Bindung oder FiveM-DB nicht erreichbar. */
    val memberCount: Int?,
    val manualMemberCount: Int,
    val activeWarnCount: Int,
    val totalWarnCount: Int,
    val trialRemainingDays: Long?,
    val trialExpired: Boolean,
    val buildProtectionRemainingDays: Long?,
    val dissolved: Boolean,
)

data class FactionDetailDto(
    val id: Long,
    val name: String,
    val shortName: String?,
    val type: FactionType,
    val status: FactionStatus,
    val color: String,
    val jobName: String?,
    val jobLabel: String?,
    val description: String?,
    val leadership: String?,
    /** Nur bei [FactionType.ILLEGAL] in der UI sichtbar — siehe `Faction.routes`. */
    val routes: String?,
    /** Standort (PLZ) — im Gegensatz zu [routes] bei **jedem** Fraktionstyp sichtbar. */
    val location: String?,
    val officialSince: LocalDate?,
    val trialStartAt: LocalDate?,
    val trialEndAt: LocalDate?,
    val trialRemainingDays: Long?,
    /** Testphase-Ende liegt in der Vergangenheit, Status steht aber noch auf TEST_PHASE. */
    val trialExpired: Boolean,
    val buildProtectionEndAt: LocalDate?,
    val buildProtectionRemainingDays: Long?,
    val dissolved: Boolean,
    val dissolvedAt: LocalDateTime?,
    val dissolvedReason: String?,
    val dissolvedByName: String?,
    val createdByName: String?,
    val createdAt: LocalDateTime,
)

/**
 * Platzauslastung einer **illegalen** Fraktion: 15 Grundplätze plus zugekaufte Zusatzplätze
 * gegen die tatsächliche Mitgliederzahl.
 *
 * Wird nur für [FactionType.ILLEGAL] erzeugt (`FactionService.slotUsage` liefert sonst `null`) —
 * legale Fraktionen kaufen keine Plätze, für sie gibt es also auch keine Überschreitung.
 *
 * Die Mitgliederzahl kommt aus derselben zusammengeführten Liste, die der Mitglieder-Reiter
 * zeigt (Job **und** manuell, doppelte Charaktere zählen einmal) — sonst stünde in der Warnung
 * eine andere Zahl als in der Tabelle darunter.
 */
data class FactionSlotUsageDto(
    /** Serverweite Grundausstattung, keine Eigenschaft der einzelnen Fraktion. */
    val baseSlots: Int,
    val extraSlots: Int,
    val maxExtraSlots: Int,
    val totalSlots: Int,
    val used: Int,
    /**
     * `false` = die Mitgliederzahl ist unvollständig, weil die FiveM-DB bei einer job-gebundenen
     * Fraktion nicht erreichbar war. Dann wird **keine** Auslastung angezeigt: „12 von 17" wäre
     * schlicht falsch, und eine ausbleibende Warnung sähe aus wie „alles im Rahmen".
     */
    val reliable: Boolean,
) {
    val exceeded: Boolean get() = reliable && used > totalSlots
    val over: Int get() = (used - totalSlots).coerceAtLeast(0)
    val free: Int get() = (totalSlots - used).coerceAtLeast(0)
}

/**
 * Eingabe des Anlegen-Formulars auf der Liste — bewusst nur das Nötigste.
 * Alles Weitere wird danach auf der Detailseite **inline** je Feld gepflegt
 * (`FactionService.updateField`), es gibt kein Sammel-Bearbeiten-Formular mehr.
 */
data class FactionForm(
    val name: String,
    val shortName: String?,
    val type: FactionType,
    val jobName: String?,
    val color: String,
)

/** Woher ein Mitglied stammt — bestimmt Badge und ob „Entfernen" angeboten wird. */
enum class MemberSource(val color: String) : de.topicelite.admin_panel.i18n.Translatable {
    JOB("#3b82f6"),
    MANUAL("#a78bfa"),
    BOTH("#34d399");

    override val labelKey: String get() = "faction.member-source.${name.lowercase()}"
}

data class FactionMemberRowDto(
    /** `null` bei reinen Job-Mitgliedern — nur manuelle Einträge sind entfernbar. */
    val memberId: Long?,
    val identifier: String,
    val licenseHash: String,
    val charNum: Int,
    val name: String,
    val jobGrade: Int?,
    val gradeLabel: String?,
    val roleLabel: String?,
    val note: String?,
    val source: MemberSource,
    val lastSeen: LocalDateTime?,
    /** Am Boden laut `ina_bl_ambulance` (offener Eintrag in `ems_deaths`), siehe [EmsDeathStage]. */
    val isDead: Boolean,
    /** Manuell verknüpft, aber in der Game-DB nicht (mehr) auffindbar. */
    val missingInFiveM: Boolean,
    /**
     * Im Multijob-System für diesen Job suspendiert — kann damit nicht on-duty gehen.
     * Read-only; gesetzt wird das ausschließlich im Bossmenü.
     */
    val suspended: Boolean = false,
    /** Stufe am Boden (`downed`/`unconscious`/`cardiac_arrest`/`dead`), `null` = steht. */
    val deathStage: String? = null,
) {
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    val characterPath: String? get() = CharacterLinks.view(identifier)
}

data class FactionMembersDto(
    val rows: List<FactionMemberRowDto>,
    /** Fraktion hat einen Job hinterlegt. */
    val jobBound: Boolean,
    val jobLabel: String?,
    /**
     * `false` = FiveM-DB war nicht erreichbar. Ohne dieses Flag sähe ein DB-Ausfall in der UI
     * aus wie „Fraktion hat keine Mitglieder".
     */
    val dbReachable: Boolean,
) {
    val jobRows: List<FactionMemberRowDto> get() = rows.filter { it.source != MemberSource.MANUAL }
    val manualRows: List<FactionMemberRowDto> get() = rows.filter { it.source != MemberSource.JOB }
}

/**
 * Ergebnis von „Alle Mitglieder entlassen".
 *
 * @param viaFallback mindestens eine Anstellung lief über den DB-Fallback — im Spiel erst nach
 *   einem Neustart von `te_jobs` sichtbar.
 */
data class DismissAllResult(
    val jobsRemoved: Int,
    val linksRemoved: Int,
    val failed: List<String>,
    val viaFallback: Boolean,
)

/** Autocomplete-Treffer im „Mitglied verknüpfen"-Modal. */
data class CharSuggestDto(
    val identifier: String,
    val label: String,
)

data class FactionWarnDto(
    val id: Long,
    /**
     * Laufende Nummer („2. Fraktionswarn"). `null` bei aufgehobenen Warns — die zählen nicht mit,
     * dadurch heilt sich die Nummerierung nach einem Revoke selbst. Wird nicht persistiert.
     */
    val ordinal: Int?,
    val reason: String,
    val durationDays: Int,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime,
    /** Ablaufdatum überschritten. Der Datensatz bleibt trotzdem für immer erhalten. */
    val expired: Boolean,
    val remainingDays: Long,
    val revoked: Boolean,
    val revokedAt: LocalDateTime?,
    val revokedReason: String?,
    val issuedByName: String?,
    val revokedByName: String?,
    /** Es gibt bereits eine öffentliche Bekanntmachung zu diesem Warn. */
    val hasAnnouncement: Boolean,
) {
    /** Weder aufgehoben noch abgelaufen. */
    val active: Boolean get() = !revoked && !expired
}

data class FactionAllianceDto(
    val id: Long,
    val factionAId: Long?,
    val factionAName: String,
    val factionBId: Long?,
    val factionBName: String,
    val status: AllianceStatus,
    val submittedAt: LocalDate?,
    val approvedAt: LocalDate?,
    val endedAt: LocalDate?,
    val conditions: String?,
    val endedReason: String?,
    val createdByName: String?,
) {
    val open: Boolean get() = status == AllianceStatus.SUBMITTED || status == AllianceStatus.ACTIVE
}

data class FactionDocDto(
    val id: Long,
    val title: String,
    val body: String,
    val entryDate: LocalDate,
    val factionIds: List<Long>,
    val factionNames: List<String>,
    val createdByName: String?,
    val createdAt: LocalDateTime,
    val editedByName: String?,
    val editedAt: LocalDateTime?,
)

data class FactionAnnouncementDto(
    val id: Long,
    val kind: AnnouncementKind,
    val factionId: Long?,
    val factionName: String?,
    val title: String,
    val body: String,
    val publishedAt: LocalDateTime,
    val createdByName: String?,
    val withdrawn: Boolean,
    val withdrawnAt: LocalDateTime?,
    val withdrawnByName: String?,
    val withdrawnReason: String?,
    /** Bereits nach Discord gepostet — sperrt ein zweites Veröffentlichen. */
    val publishedToDiscord: Boolean,
    val publishedToDiscordAt: LocalDateTime?,
    val publishedToDiscordByName: String?,
    /**
     * Fertig formatierter Meldungstext. Genau dieser String würde ein späterer
     * Discord-Post verwenden — der Erweiterungspunkt hängt an derselben Funktion.
     */
    val previewText: String,
)

/** Vorbelegung des Bekanntmachungs-Modals aus einem internen Vorgang. */
data class AnnouncementDraft(
    val kind: AnnouncementKind,
    val factionId: Long?,
    val title: String,
    val body: String,
    val sourceWarnId: Long?,
    val sourceAllianceId: Long?,
)

/**
 * Eine Zeile im Reiter „Verlauf". [oldValue]/[newValue] sind Anzeige-Strings, wie sie zum
 * Zeitpunkt der Änderung galten — siehe `FactionAuditEntry`.
 */
data class FactionAuditDto(
    val id: Long,
    val field: String,
    val label: String,
    val oldValue: String?,
    val newValue: String?,
    val changedByName: String?,
    val changedAt: LocalDateTime,
) {
    /**
     * Phasenwechsel werden im Verlauf anders hervorgehoben als normale Feldänderungen.
     *
     * `this.field` ist Absicht: ein blosses `field` wäre in einem Getter das **Backing Field**
     * dieser Property (Boolean), nicht die gleichnamige Konstruktor-Property.
     */
    val phaseChange: Boolean get() = this.field == "status"
}
