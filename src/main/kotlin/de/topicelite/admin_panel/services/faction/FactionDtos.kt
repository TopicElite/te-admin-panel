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
 * A refused faction action. `FactionWrites` (faction controller) shows [problem] in the user's language;
 * the exception message is only the key (for logs).
 */
class FactionException(val problem: UiMessage) : IllegalArgumentException(problem.toString())

/**
 * Template models of the faction management.
 *
 * `spring.jpa.open-in-view=false`: an entity must **never** reach the model, otherwise every lazy
 * access in the template throws a `LazyInitializationException`. All mapping happens inside the
 * service transaction.
 *
 * Derived values (remaining days, "expired", warn ordinal) are likewise computed *once in the service*,
 * not in the template and not in the DB.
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
    /** `null` = no job binding or FiveM DB unreachable. */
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
    /** Shown in the UI only for [FactionType.ILLEGAL], see `Faction.routes`. */
    val routes: String?,
    /** Unlike [routes], shown for **every** faction type. */
    val location: String?,
    val officialSince: LocalDate?,
    val trialStartAt: LocalDate?,
    val trialEndAt: LocalDate?,
    val trialRemainingDays: Long?,
    /** Test phase end is in the past, but the status is still TEST_PHASE. */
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
 * Slot usage of an **illegal** faction: base slots plus purchased extra slots against the actual
 * member count.
 *
 * Only created for [FactionType.ILLEGAL] (`FactionService.slotUsage` returns `null` otherwise);
 * legal factions buy no slots.
 *
 * The member count comes from the same merged list the members tab shows (job **and** manual,
 * duplicate characters count once), so the warning matches the table below it.
 */
data class FactionSlotUsageDto(
    /** Server-wide setting, not a property of the single faction. */
    val baseSlots: Int,
    val extraSlots: Int,
    val maxExtraSlots: Int,
    val totalSlots: Int,
    val used: Int,
    /**
     * `false` = the member count is incomplete because the FiveM DB was unreachable for a job-bound
     * faction. Then **no** usage is shown: a wrong count, or a missing warning that looks like
     * "within limits", would mislead.
     */
    val reliable: Boolean,
) {
    val exceeded: Boolean get() = reliable && used > totalSlots
    val over: Int get() = (used - totalSlots).coerceAtLeast(0)
    val free: Int get() = (totalSlots - used).coerceAtLeast(0)
}

/**
 * Input of the create form on the list, deliberately minimal. Everything else is edited
 * **inline** per field on the detail page (`FactionService.updateField`).
 */
data class FactionForm(
    val name: String,
    val shortName: String?,
    val type: FactionType,
    val jobName: String?,
    val color: String,
)

/** Where a member comes from; decides the badge and whether "Remove" is offered. */
enum class MemberSource(val color: String) : de.topicelite.admin_panel.i18n.Translatable {
    JOB("#3b82f6"),
    MANUAL("#a78bfa"),
    BOTH("#34d399");

    override val labelKey: String get() = "faction.member-source.${name.lowercase()}"
}

data class FactionMemberRowDto(
    /** `null` for job-only members; only manual entries can be removed. */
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
    /** Downed according to the ambulance script (open row in `ems_deaths`), see [EmsDeathStage]. */
    val isDead: Boolean,
    /** Linked manually, but no longer found in the game DB. */
    val missingInFiveM: Boolean,
    /**
     * Suspended for this job in the multijob system, so cannot go on duty.
     * Read-only; set only in the boss menu.
     */
    val suspended: Boolean = false,
    /** Downed stage (`downed`/`unconscious`/`cardiac_arrest`/`dead`), `null` = standing. */
    val deathStage: String? = null,
) {
    val deathLabel: String? get() = EmsDeathStage.label(deathStage)
    val characterPath: String? get() = CharacterLinks.view(identifier)
}

data class FactionMembersDto(
    val rows: List<FactionMemberRowDto>,
    val jobBound: Boolean,
    val jobLabel: String?,
    /**
     * `false` = FiveM DB unreachable. Without this flag a DB outage would look like
     * "faction has no members" in the UI.
     */
    val dbReachable: Boolean,
) {
    val jobRows: List<FactionMemberRowDto> get() = rows.filter { it.source != MemberSource.MANUAL }
    val manualRows: List<FactionMemberRowDto> get() = rows.filter { it.source != MemberSource.JOB }
}

/**
 * Result of "Dismiss all members".
 *
 * @param viaFallback at least one employment went through the DB fallback; visible in game only after
 *   a restart of `te_jobs`.
 */
data class DismissAllResult(
    val jobsRemoved: Int,
    val linksRemoved: Int,
    val failed: List<String>,
    val viaFallback: Boolean,
)

/** Autocomplete hit in the "Link member" modal. */
data class CharSuggestDto(
    val identifier: String,
    val label: String,
)

data class FactionWarnDto(
    val id: Long,
    /**
     * Ordinal ("2nd faction warn"). `null` for revoked warns: they do not count, so the numbering
     * heals itself after a revoke. Not persisted.
     */
    val ordinal: Int?,
    val reason: String,
    val durationDays: Int,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime,
    /** Past the expiry date; the record is still kept forever. */
    val expired: Boolean,
    val remainingDays: Long,
    val revoked: Boolean,
    val revokedAt: LocalDateTime?,
    val revokedReason: String?,
    val issuedByName: String?,
    val revokedByName: String?,
    /** A public announcement for this warn already exists. */
    val hasAnnouncement: Boolean,
) {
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
    /** Already posted to Discord; blocks a second publish. */
    val publishedToDiscord: Boolean,
    val publishedToDiscordAt: LocalDateTime?,
    val publishedToDiscordByName: String?,
    /** The final text, exactly as it is posted to Discord. */
    val previewText: String,
)

/** Prefill of the announcement modal from an internal event. */
data class AnnouncementDraft(
    val kind: AnnouncementKind,
    val factionId: Long?,
    val title: String,
    val body: String,
    val sourceWarnId: Long?,
    val sourceAllianceId: Long?,
)

/**
 * A row in the "History" tab. [oldValue]/[newValue] are display strings as they were at the time
 * of the change, see `FactionAuditEntry`.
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
     * Phase changes are highlighted differently from normal field changes.
     *
     * `this.field` is intentional: a bare `field` in a getter is the **backing field** of this
     * property (Boolean), not the constructor property of the same name.
     */
    val phaseChange: Boolean get() = this.field == "status"
}
