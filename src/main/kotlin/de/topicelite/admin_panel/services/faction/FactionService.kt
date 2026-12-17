package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.enums.FactionType
import de.topicelite.admin_panel.models.fiveMDatabase.FiveMJobInfo
import de.topicelite.admin_panel.repositories.FactionMemberRepository
import de.topicelite.admin_panel.repositories.FactionRepository
import de.topicelite.admin_panel.repositories.FactionWarnRepository
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.fivem.FiveMFactionQueryService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Master data of the factions.
 *
 * **Expiry logic lives only here.** Test phase and build protection are stored as absolute end
 * dates; whether they are still running is computed against `SystemTime.today()` on every mapping.
 * There is deliberately **no `@Scheduled` job** advancing the status: an expired test phase is a
 * decision for the team, not an automatism.
 */
@Service
@Transactional
class FactionService(
    private val factionRepository: FactionRepository,
    private val factionWarnRepository: FactionWarnRepository,
    private val factionMemberRepository: FactionMemberRepository,
    private val fiveMFactionQueryService: FiveMFactionQueryService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val factionAuditService: FactionAuditService,
    private val settings: de.topicelite.admin_panel.settings.SettingsService,
    private val rules: FactionRules,
) {

    /**
     * Member slots **every** illegal faction has without purchase (setting `factions.base-slots`,
     * 0 = slots are not tracked), and the cap on purchasable extra slots (`factions.max-extra-slots`).
     * A server-wide rule, hence a setting and not a column; see `Faction.extraSlots`.
     */
    private val baseSlots: Int get() = settings.get(de.topicelite.admin_panel.settings.HouseRuleSettings.FACTION_BASE_SLOTS)
    private val maxExtraSlots: Int get() = settings.get(de.topicelite.admin_panel.settings.HouseRuleSettings.FACTION_MAX_EXTRA_SLOTS)

    /**
     * Overview list. Deliberately uses four aggregate queries instead of per-faction lookups, which
     * would be an N+1 across two databases.
     */
    @Transactional(readOnly = true)
    fun getOverview(): List<FactionListItemDto> {
        val now = utcNow()
        val factions = factionRepository.findAllWithRelations()

        val activeWarns = factionWarnRepository.countActiveGroupedByFaction(now).toCountMap()
        val totalWarns = factionWarnRepository.countTotalGroupedByFaction().toCountMap()
        val manualMembers = factionMemberRepository.countGroupedByFaction().toCountMap()

        val jobLabels = jobLabelMap()
        val jobCounts = fiveMFactionQueryService.countMembersByJobs(
            factions.mapNotNull { it.jobName }.distinct()
        )

        return factions.map { f ->
            val id = f.id ?: 0L
            FactionListItemDto(
                id = id,
                name = f.name,
                shortName = f.shortName,
                type = f.type,
                status = f.status,
                color = f.color,
                jobName = f.jobName,
                jobLabel = f.jobName?.let { jobLabels[it] ?: it },
                memberCount = f.jobName?.let { jobCounts[it] ?: 0 },
                manualMemberCount = manualMembers[id]?.toInt() ?: 0,
                activeWarnCount = activeWarns[id]?.toInt() ?: 0,
                totalWarnCount = totalWarns[id]?.toInt() ?: 0,
                trialRemainingDays = remainingDays(f.trialEndAt),
                trialExpired = isTrialExpired(f),
                buildProtectionRemainingDays = remainingDays(f.buildProtectionEndAt),
                dissolved = f.status == FactionStatus.DISSOLVED,
            )
        }
    }

    @Transactional(readOnly = true)
    fun getDetail(id: Long): FactionDetailDto? {
        val f = factionRepository.findByIdWithRelations(id) ?: return null
        val jobLabels = if (f.jobName != null) jobLabelMap() else emptyMap()
        return FactionDetailDto(
            id = f.id ?: 0L,
            name = f.name,
            shortName = f.shortName,
            type = f.type,
            status = f.status,
            color = f.color,
            jobName = f.jobName,
            jobLabel = f.jobName?.let { jobLabels[it] ?: it },
            description = f.description,
            leadership = f.leadership,
            routes = f.routes,
            location = f.location,
            officialSince = f.officialSince,
            trialStartAt = f.trialStartAt,
            trialEndAt = f.trialEndAt,
            trialRemainingDays = remainingDays(f.trialEndAt),
            trialExpired = isTrialExpired(f),
            buildProtectionEndAt = f.buildProtectionEndAt,
            buildProtectionRemainingDays = remainingDays(f.buildProtectionEndAt),
            dissolved = f.status == FactionStatus.DISSOLVED,
            dissolvedAt = f.dissolvedAt,
            dissolvedReason = f.dissolvedReason,
            dissolvedByName = f.dissolvedBy?.user?.username,
            createdByName = f.createdBy?.user?.username,
            createdAt = f.createdAt,
        )
    }

    /**
     * Slot usage of an illegal faction; `null` for all other types, which buy no slots.
     *
     * Takes the **finished** member list instead of counting itself: the caller loaded it for the
     * members tab anyway (one FiveM DB round trip), and only this way the warning shows the same
     * count as the table below it.
     */
    fun slotUsage(faction: Faction, members: FactionMembersDto): FactionSlotUsageDto? {
        if (faction.type != FactionType.ILLEGAL) return null
        val base = baseSlots
        if (base == 0) return null  // slots are not tracked on this installation
        return FactionSlotUsageDto(
            baseSlots = base,
            extraSlots = faction.extraSlots,
            maxExtraSlots = maxExtraSlots,
            totalSlots = base + faction.extraSlots,
            used = members.rows.size,
            // Without a job binding all members are in the panel DB, so a FiveM outage does not
            // make the count inaccurate. That is the usual case for illegal factions.
            reliable = members.dbReachable || !members.jobBound,
        )
    }

    @Transactional(readOnly = true)
    fun getEntity(id: Long): Faction =
        factionRepository.findById(id).orElseThrow { FactionException(UiMessage("faction.error.not-found")) }

    /** Factions bound to this FiveM job, for the back link on the job page. */
    @Transactional(readOnly = true)
    fun findByJobName(jobName: String): List<Faction> = factionRepository.findByJobName(jobName)

    /** Empty while the FiveM DB is unreachable. */
    @Transactional(readOnly = true)
    fun getAllJobsForSelect(): List<FiveMJobInfo> = fiveMCharacterService.getAllJobs()

    fun create(form: FactionForm, webUser: WebUser): Faction {
        val name = form.name.trim()
        if (name.isBlank()) throw FactionException(UiMessage("faction.error.name-empty"))
        if (factionRepository.existsByNameIgnoreCase(name)) throw FactionException(UiMessage("faction.error.name-taken", name))
        val jobName = validateJob(form.jobName)

        return factionRepository.save(
            Faction(
                name = name,
                shortName = form.shortName?.trim()?.ifBlank { null },
                type = form.type,
                jobName = jobName,
                color = form.color.ifBlank { DEFAULT_COLOR },
                createdBy = webUser,
            )
        )
    }

    /**
     * Single-field update for inline editing on the detail page.
     *
     * Deliberately **one** route with an allowlist ([editableFields]) instead of one endpoint per field:
     * the allowlist shows at a glance what is writable from outside. Everything else is refused, notably
     * `status` (goes through [transitionTo]/[dissolve], which maintain the dissolution data) and all
     * derived values.
     *
     * A blank value clears the field where allowed; the name refuses it.
     */
    fun updateField(id: Long, field: String, rawValue: String?, webUser: WebUser) {
        val faction = getEntity(id)
        val editable = editableFields[field] ?: throw FactionException(UiMessage("faction.error.unknown-field", field))
        val before = editable.display(faction)
        editable.apply(faction, rawValue?.trim()?.ifBlank { null })

        faction.updatedAt = utcNow()
        factionRepository.save(faction)
        factionAuditService.record(faction, field, before, editable.display(faction), webUser.user)
    }

    /** A field writable from outside: value for the history, check and set (label `faction.history.field.<field>`). */
    private class EditableField(
        val display: (Faction) -> String,
        val apply: (Faction, String?) -> Unit,
    )

    private val editableFields: Map<String, EditableField> = mapOf(
        "name" to EditableField({ factionAuditService.format(it.name) }) { f, value ->
            val name = value ?: throw FactionException(UiMessage("faction.error.name-empty"))
            if (factionRepository.existsByNameIgnoreCaseAndIdNot(name, f.id!!)) {
                throw FactionException(UiMessage("faction.error.name-taken-other", name))
            }
            f.name = name
        },
        "shortName" to EditableField({ factionAuditService.format(it.shortName) }) { f, value -> f.shortName = value },
        "type" to EditableField({ factionAuditService.value(it.type) }) { f, value ->
            f.type = FactionType.entries.find { it.name == value } ?: throw FactionException(UiMessage("faction.error.unknown-type"))
        },
        "color" to EditableField({ it.color }) { f, value -> f.color = value ?: DEFAULT_COLOR },
        "jobName" to EditableField({ factionAuditService.format(it.jobName) }) { f, value -> f.jobName = validateJob(value) },
        "leadership" to EditableField({ factionAuditService.format(it.leadership) }) { f, value -> f.leadership = value },
        "routes" to EditableField({ factionAuditService.format(it.routes) }) { f, value -> f.routes = value },
        "location" to EditableField({ factionAuditService.format(it.location) }) { f, value -> f.location = value },
        "extraSlots" to EditableField({ it.extraSlots.toString() }) { f, value -> f.extraSlots = parseExtraSlots(value) },
        "description" to EditableField({ factionAuditService.format(it.description) }) { f, value -> f.description = value },
        "officialSince" to EditableField({ factionAuditService.format(it.officialSince) }) { f, value ->
            f.officialSince = parseDate(value)
        },
        "trialEndAt" to EditableField({ factionAuditService.format(it.trialEndAt) }) { f, value ->
            f.trialEndAt = parseDate(value)
        },
        "buildProtectionEndAt" to EditableField({ factionAuditService.format(it.buildProtectionEndAt) }) { f, value ->
            f.buildProtectionEndAt = parseDate(value)
        },
    )

    /** Blank = no extra slots: "nothing entered" and "nothing purchased" mean the same. */
    private fun parseExtraSlots(value: String?): Int {
        val extra = if (value == null) 0 else value.toIntOrNull()
            ?: throw FactionException(UiMessage("faction.error.not-a-number", value))
        val max = maxExtraSlots
        if (extra !in 0..max) throw FactionException(UiMessage("faction.error.extra-slots", max))
        return extra
    }

    private fun parseDate(value: String?): LocalDate? =
        value?.let {
            runCatching { LocalDate.parse(it) }
                .getOrElse { throw FactionException(UiMessage("faction.error.invalid-date", value)) }
        }

    /**
     * Moves the faction to another phase.
     *
     * Only the transitions from [FactionStatus.allows] are permitted; each phase has its own button,
     * and the server checks again so a crafted POST cannot bypass the UI.
     *
     * [FactionStatus.DISSOLVED] is not reachable here: dissolving needs a reason and goes through [dissolve].
     */
    fun transitionTo(id: Long, target: FactionStatus, webUser: WebUser) {
        if (target == FactionStatus.DISSOLVED) throw FactionException(UiMessage("faction.error.use-dissolve"))
        val faction = getEntity(id)
        if (!faction.status.allows(target, rules.trial())) {
            throw FactionException(UiMessage("faction.error.transition", UiMessage(faction.status.labelKey), UiMessage(target.labelKey)))
        }

        // Back from dissolution: clear the dissolution data, otherwise the red tile stays on an
        // active faction.
        if (faction.status == FactionStatus.DISSOLVED) {
            faction.dissolvedAt = null
            faction.dissolvedReason = null
            faction.dissolvedBy = null
        }
        // Without the test phase a draft becomes active directly; it is official from that day on.
        if (faction.status == FactionStatus.DRAFT && faction.officialSince == null) faction.officialSince = SystemTime.today()
        val before = factionAuditService.value(faction.status)
        faction.status = target
        faction.updatedAt = utcNow()
        factionRepository.save(faction)
        factionAuditService.record(faction, "status", before, factionAuditService.value(target), webUser.user)
    }

    /** Sets test phase and build protection. Only the *end dates* are stored; "still running?" follows from them. */
    fun startTrial(id: Long, startAt: LocalDate, trialDays: Long, buildProtectionDays: Long, webUser: WebUser) {
        rules.requireTrial()
        if (trialDays !in 1..MAX_TRIAL_DAYS) throw FactionException(UiMessage("faction.error.trial-days"))
        if (buildProtectionDays !in 0..MAX_BUILD_PROTECTION_DAYS) throw FactionException(UiMessage("faction.error.protection-days"))
        val faction = getEntity(id)
        if (!faction.status.allows(FactionStatus.TEST_PHASE)) {
            throw FactionException(UiMessage("faction.error.trial-from-draft", UiMessage(faction.status.labelKey)))
        }

        val beforeStatus = factionAuditService.value(faction.status)
        val beforeTrial = factionAuditService.format(faction.trialEndAt)
        val beforeProtection = factionAuditService.format(faction.buildProtectionEndAt)

        faction.trialStartAt = startAt
        faction.trialEndAt = startAt.plusDays(trialDays)
        faction.buildProtectionEndAt = if (buildProtectionDays > 0) startAt.plusDays(buildProtectionDays) else null
        faction.status = FactionStatus.TEST_PHASE
        if (faction.officialSince == null) faction.officialSince = startAt
        faction.updatedAt = utcNow()
        factionRepository.save(faction)

        // Three separate entries so the history shows how each date moved.
        factionAuditService.record(faction, "status", beforeStatus, factionAuditService.value(faction.status), webUser.user)
        factionAuditService.record(faction, "trialEndAt", beforeTrial,
            factionAuditService.format(faction.trialEndAt), webUser.user)
        factionAuditService.record(faction, "buildProtectionEndAt", beforeProtection,
            factionAuditService.format(faction.buildProtectionEndAt), webUser.user)
    }

    fun dissolve(id: Long, reason: String, webUser: WebUser) {
        val trimmed = reason.trim()
        if (trimmed.isBlank()) throw FactionException(UiMessage("faction.error.dissolve-reason"))
        val faction = getEntity(id)
        if (faction.status == FactionStatus.DISSOLVED) throw FactionException(UiMessage("faction.error.already-dissolved"))

        val beforeStatus = factionAuditService.value(faction.status)
        faction.status = FactionStatus.DISSOLVED
        faction.dissolvedAt = utcNow()
        faction.dissolvedReason = trimmed
        faction.dissolvedBy = webUser
        faction.updatedAt = utcNow()
        factionRepository.save(faction)
        factionAuditService.record(faction, "status", beforeStatus,
            factionAuditService.value(FactionStatus.DISSOLVED) + " ($trimmed)", webUser.user)
    }

    /** `null`/blank = no job binding. Otherwise the job must exist in the game DB. */
    private fun validateJob(jobName: String?): String? {
        val trimmed = jobName?.trim()?.ifBlank { null } ?: return null
        val jobs = fiveMCharacterService.getAllJobs()
        // Empty list = FiveM DB unreachable; let it pass rather than fail saving on a game DB outage.
        if (jobs.isEmpty()) return trimmed
        if (jobs.none { it.name == trimmed }) throw FactionException(UiMessage("faction.error.unknown-job", trimmed))
        return trimmed
    }

    private fun jobLabelMap(): Map<String, String> =
        fiveMCharacterService.getAllJobs().associate { it.name to it.label }

    /** Remaining full days until [end]; `null` without a date, `0` when expired. */
    private fun remainingDays(end: LocalDate?): Long? {
        if (end == null) return null
        return ChronoUnit.DAYS.between(SystemTime.today(), end).coerceAtLeast(0)
    }

    private fun isTrialExpired(f: Faction): Boolean =
        f.status == FactionStatus.TEST_PHASE && f.trialEndAt != null && f.trialEndAt!!.isBefore(SystemTime.today())

    /** Turns the `List<Array<Any>>` of `SELECT id, COUNT(..) GROUP BY id` into a map. */
    private fun List<Array<Any>>.toCountMap(): Map<Long, Long> =
        associate { (it[0] as Number).toLong() to (it[1] as Number).toLong() }

    private companion object {
        const val DEFAULT_COLOR = "#818cf8"
        const val MAX_TRIAL_DAYS = 365L
        const val MAX_BUILD_PROTECTION_DAYS = 90L
    }
}
