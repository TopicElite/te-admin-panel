package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionMember
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.models.fiveMDatabase.FactionJobMember
import de.topicelite.admin_panel.repositories.FactionMemberRepository
import de.topicelite.admin_panel.services.fivem.CharacterJobService
import de.topicelite.admin_panel.services.fivem.FiveMFactionQueryService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Merges the two member sources of a faction:
 *
 *  1. **Job**: live from the FiveM game DB (`users.job`, exact match). Nothing is mirrored in the
 *     panel; whoever changes jobs drops out of the list automatically.
 *  2. **Manual**: [FactionMember] rows. Needed for illegal factions (the game DB has no gang table)
 *     and for special cases.
 *
 * A character in both sources appears **once** with source `BOTH`; role and note come from the
 * manual entry, the grade still from `job_grades`.
 */
@Service
@Transactional
class FactionMemberService(
    private val factionMemberRepository: FactionMemberRepository,
    private val fiveMFactionQueryService: FiveMFactionQueryService,
    private val characterIds: CharacterIds,
    private val characterJobService: CharacterJobService,
    private val factionAuditService: FactionAuditService,
    private val messages: de.topicelite.admin_panel.i18n.PanelMessages,
) {

    @Transactional(readOnly = true)
    fun getMembers(faction: Faction): FactionMembersDto {
        // null = FiveM DB unreachable (not: no members). Carried through to the UI, otherwise a DB
        // outage looks like an empty faction.
        val jobRows: List<FactionJobMember>? = faction.jobName?.let { fiveMFactionQueryService.getMembersByJob(it) }
        val dbReachable = faction.jobName == null || jobRows != null

        val manual = factionMemberRepository.findByFactionWithRelations(faction)
        val liveByIdentifier = fiveMFactionQueryService.getCharactersByIdentifiers(
            manual.mapNotNull { CharacterId.parse(it.characterIdentifier) }
        )
        val manualByIdentifier = manual.associateBy { it.characterIdentifier }

        val rows = mutableListOf<FactionMemberRowDto>()

        // 1) Everything from the job, including characters that are also linked manually.
        jobRows?.forEach { live ->
            val manualEntry = manualByIdentifier[live.identifier]
            rows += toRow(
                live = live,
                manualEntry = manualEntry,
                source = if (manualEntry != null) MemberSource.BOTH else MemberSource.JOB,
            )
        }

        // 2) Manual entries NOT already covered by the job.
        val jobIdentifiers = jobRows?.map { it.identifier }?.toSet() ?: emptySet()
        manual.filter { it.characterIdentifier !in jobIdentifiers }.forEach { entry ->
            val live = liveByIdentifier[entry.characterIdentifier]
            rows += if (live != null) {
                toRow(live = live, manualEntry = entry, source = MemberSource.MANUAL)
            } else {
                // Character no longer in the game DB: show the name snapshot instead of silently
                // dropping the row.
                FactionMemberRowDto(
                    memberId = entry.id,
                    identifier = entry.characterIdentifier,
                    licenseHash = characterIds.licenseHash(entry.characterIdentifier).orEmpty(),
                    charNum = characterIds.slot(entry.characterIdentifier) ?: 1,
                    name = entry.characterName.ifBlank { entry.characterIdentifier },
                    jobGrade = null,
                    gradeLabel = null,
                    roleLabel = entry.roleLabel,
                    note = entry.note,
                    source = MemberSource.MANUAL,
                    lastSeen = null,
                    isDead = false,
                    missingInFiveM = true,
                )
            }
        }

        return FactionMembersDto(
            rows = rows.sortedWith(
                compareByDescending<FactionMemberRowDto> { it.jobGrade ?: -1 }.thenBy { it.name }
            ),
            jobBound = faction.jobName != null,
            jobLabel = jobRows?.firstOrNull()?.jobLabel ?: faction.jobName,
            dbReachable = dbReachable,
        )
    }

    fun addManualMember(faction: Faction, identifier: String, roleLabel: String?, note: String?, webUser: WebUser) {
        val trimmed = identifier.trim()
        val format = characterIds.format()
        if (!format.matches(trimmed)) throw FactionException(UiMessage("faction.error.identifier-format", format.template))
        if (factionMemberRepository.existsByFactionAndCharacterIdentifier(faction, trimmed)) {
            throw FactionException(UiMessage("faction.error.already-linked"))
        }
        // Check existence to avoid dead links. If the game DB is down, findCharacter returns null and
        // linking aborts instead of guessing. An identifier that matches the format but is too long
        // counts as "not found".
        val live = CharacterId.parse(trimmed)?.let(fiveMFactionQueryService::findCharacter)
            ?: throw FactionException(UiMessage("faction.error.character-not-found", trimmed))

        factionMemberRepository.save(
            FactionMember(
                faction = faction,
                characterIdentifier = trimmed,
                characterName = live.fullName,
                roleLabel = roleLabel?.trim()?.ifBlank { null },
                note = note?.trim()?.ifBlank { null },
                addedBy = webUser,
            )
        )
    }

    fun updateManualMember(memberId: Long, roleLabel: String?, note: String?) {
        val entry = factionMemberRepository.findById(memberId)
            .orElseThrow { FactionException(UiMessage("faction.error.member-not-found")) }
        entry.roleLabel = roleLabel?.trim()?.ifBlank { null }
        entry.note = note?.trim()?.ifBlank { null }
        factionMemberRepository.save(entry)
    }

    fun removeManualMember(memberId: Long) {
        val entry = factionMemberRepository.findById(memberId)
            .orElseThrow { FactionException(UiMessage("faction.error.member-not-found")) }
        factionMemberRepository.delete(entry)
    }

    /**
     * "Dismiss all members", only for dissolved factions.
     *
     * Job members lose the multijob employment via [CharacterJobService.removeJob], the same path as the
     * character page (te_bridge, no DB fallback: with the server unreachable each one fails); if it was
     * their active job, the multijob script sets its default job. Manual links are deleted. One failed
     * character does not stop the others; it is listed in the result. The names go into the history
     * so it stays traceable who was a member.
     */
    fun dismissAll(faction: Faction, webUser: WebUser): DismissAllResult {
        if (faction.status != FactionStatus.DISSOLVED) throw FactionException(UiMessage("faction.error.only-dissolved"))
        val members = getMembers(faction)
        if (!members.dbReachable) throw FactionException(UiMessage("faction.error.db-unchanged"))

        val jobName = faction.jobName
        var jobsRemoved = 0
        var viaFallback = false
        val failed = mutableListOf<String>()
        if (jobName != null) {
            members.jobRows.forEach { m ->
                // Rows of the employment table as stored; one that cannot be an identifier fails on its own.
                val id = CharacterId.orNull(m.identifier)
                if (id == null) {
                    failed += "${m.name}: ${messages.get("fivem.common.invalid-character")}"
                    return@forEach
                }
                val result = characterJobService.removeJob(id, jobName)
                if (result.success) {
                    jobsRemoved++
                    if (!result.viaApi) viaFallback = true
                } else {
                    failed += "${m.name}: ${messages.get(result.message)}"
                }
            }
        }

        val manual = factionMemberRepository.findByFactionWithRelations(faction)
        factionMemberRepository.deleteAll(manual)

        factionAuditService.record(
            faction, "members",
            members.rows.joinToString(", ") { it.name }.ifBlank { null },
            if (failed.isEmpty()) StoredText.of("faction.history.dismissed-all")
            else StoredText.of("faction.history.dismissed-all-failed", failed.size.toString()),
            webUser.user,
        )
        return DismissAllResult(jobsRemoved, manual.size, failed, viaFallback)
    }

    @Transactional(readOnly = true)
    fun searchCharacters(query: String): List<CharSuggestDto> =
        fiveMFactionQueryService.searchCharactersForLink(query).map {
            CharSuggestDto(
                identifier = it.identifier,
                label = "${it.fullName} · ${it.jobLabel} · ${it.identifier}",
            )
        }

    private fun toRow(live: FactionJobMember, manualEntry: FactionMember?, source: MemberSource) =
        FactionMemberRowDto(
            memberId = manualEntry?.id,
            identifier = live.identifier,
            licenseHash = live.licenseHash,
            charNum = live.charNum,
            name = live.fullName,
            jobGrade = live.jobGrade,
            gradeLabel = live.gradeLabel,
            roleLabel = manualEntry?.roleLabel,
            note = manualEntry?.note,
            source = source,
            lastSeen = live.lastSeen,
            isDead = live.isDead,
            missingInFiveM = false,
            suspended = live.suspended,
            deathStage = live.deathStage,
        )
}
