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
 * Führt die beiden Mitglieder-Quellen einer Fraktion zusammen:
 *
 *  1. **Job** — live aus der FiveM-Game-DB (`users.job`, exakter Vergleich). Nichts davon wird
 *     im Panel gespiegelt; wer den Job wechselt, verschwindet automatisch aus der Liste.
 *  2. **Manuell** — [FactionMember]-Zeilen. Nötig für illegale Fraktionen (es gibt keine
 *     Gang-Tabelle in der Game-DB) und für Sonderfälle.
 *
 * Ist ein Charakter in beiden Quellen, erscheint er **einmal** mit Quelle `BOTH`; Rolle und
 * Notiz aus dem manuellen Eintrag gewinnen, der Rang kommt weiter aus `job_grades`.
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
        // null = FiveM-DB nicht erreichbar (nicht: keine Mitglieder). Die Unterscheidung geht
        // bis in die UI durch, sonst sieht ein DB-Ausfall aus wie eine leere Fraktion.
        val jobRows: List<FactionJobMember>? = faction.jobName?.let { fiveMFactionQueryService.getMembersByJob(it) }
        val dbReachable = faction.jobName == null || jobRows != null

        val manual = factionMemberRepository.findByFactionWithRelations(faction)
        val liveByIdentifier = fiveMFactionQueryService.getCharactersByIdentifiers(
            manual.mapNotNull { CharacterId.parse(it.characterIdentifier) }
        )
        val manualByIdentifier = manual.associateBy { it.characterIdentifier }

        val rows = mutableListOf<FactionMemberRowDto>()

        // 1) Alles, was über den Job kommt — inkl. der Fälle, die zusätzlich manuell verknüpft sind.
        jobRows?.forEach { live ->
            val manualEntry = manualByIdentifier[live.identifier]
            rows += toRow(
                live = live,
                manualEntry = manualEntry,
                source = if (manualEntry != null) MemberSource.BOTH else MemberSource.JOB,
            )
        }

        // 2) Manuelle Einträge, die NICHT schon über den Job drin sind.
        val jobIdentifiers = jobRows?.map { it.identifier }?.toSet() ?: emptySet()
        manual.filter { it.characterIdentifier !in jobIdentifiers }.forEach { entry ->
            val live = liveByIdentifier[entry.characterIdentifier]
            rows += if (live != null) {
                toRow(live = live, manualEntry = entry, source = MemberSource.MANUAL)
            } else {
                // Charakter existiert in der Game-DB nicht mehr → Namens-Snapshot anzeigen,
                // statt die Zeile stillschweigend zu verlieren.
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
        // Existenz prüfen, damit keine Karteileiche entsteht. Ist die Game-DB weg, liefert
        // findCharacter null — dann bricht das Verknüpfen bewusst ab statt zu raten. Eine Kennung, die das
        // Format trifft, aber zu lang ist, gilt wie bisher als „nicht gefunden“.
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
     * „Alle Mitglieder entlassen" — nur bei aufgelösten Fraktionen.
     *
     * Job-Mitglieder verlieren die Multijob-Anstellung über [CharacterJobService.removeJob], also
     * genau den Weg der Charakter-Seite (te_bridge, ohne DB-Rückfall: bei nicht erreichbarem Server
     * scheitert jeder einzeln); war es ihr aktiver Job, setzt das Multijob-Skript seinen Standard-Job. Manuelle Verknüpfungen werden
     * gelöscht. Ein Fehlschlag bei einem Charakter bricht die anderen nicht ab — er steht im
     * Ergebnis. Die Namen landen im Verlauf, damit nachvollziehbar bleibt, wer drin war.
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
                // Zeilen der Anstellungstabelle, so wie gespeichert; eine, die keine Kennung sein kann, scheitert allein.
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
