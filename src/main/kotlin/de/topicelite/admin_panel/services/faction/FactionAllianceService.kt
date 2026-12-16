package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAlliance
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.AllianceStatus
import de.topicelite.admin_panel.repositories.FactionAllianceRepository
import de.topicelite.admin_panel.repositories.FactionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

/**
 * Bündnisse zwischen zwei Fraktionen.
 *
 * Das Paar wird beim Anlegen **deterministisch sortiert** (kleinere id → `factionA`). Ohne das
 * entstehen A/B- und B/A-Zeilen, die der Duplikat-Check nicht mehr als dasselbe Bündnis erkennt.
 */
@Service
@Transactional
class FactionAllianceService(
    private val factionAllianceRepository: FactionAllianceRepository,
    private val factionRepository: FactionRepository,
    private val rules: FactionRules,
) {
    @Transactional(readOnly = true)
    fun getAll(): List<FactionAllianceDto> = factionAllianceRepository.findAllWithFactions().map { toDto(it) }

    @Transactional(readOnly = true)
    fun getForFaction(faction: Faction): List<FactionAllianceDto> =
        factionAllianceRepository.findByFaction(faction).map { toDto(it) }

    fun create(
        factionAId: Long,
        factionBId: Long,
        submittedAt: LocalDate?,
        conditions: String?,
        webUser: WebUser,
    ): FactionAlliance {
        rules.requireAlliances()
        if (factionAId == factionBId) throw FactionException(UiMessage("faction.error.alliance-self"))
        val first = loadFaction(factionAId)
        val second = loadFaction(factionBId)
        if (factionAllianceRepository.existsOpenBetween(first, second)) {
            throw FactionException(UiMessage("faction.error.alliance-exists", first.name, second.name))
        }

        // Sortiert ablegen — siehe Klassen-Kommentar.
        val (a, b) = if ((first.id ?: 0) <= (second.id ?: 0)) first to second else second to first

        return factionAllianceRepository.save(
            FactionAlliance(
                factionA = a,
                factionB = b,
                status = AllianceStatus.SUBMITTED,
                submittedAt = submittedAt ?: SystemTime.today(),
                conditions = conditions?.trim()?.ifBlank { null },
                createdBy = webUser,
            )
        )
    }

    fun approve(id: Long, approvedAt: LocalDate?, webUser: WebUser) {
        rules.requireAlliances()
        val alliance = getEntity(id)
        if (alliance.status != AllianceStatus.SUBMITTED) throw FactionException(UiMessage("faction.error.alliance-approve"))
        alliance.status = AllianceStatus.ACTIVE
        alliance.approvedAt = approvedAt ?: SystemTime.today()
        alliance.decidedBy = webUser
        factionAllianceRepository.save(alliance)
    }

    fun end(id: Long, status: AllianceStatus, endedAt: LocalDate?, reason: String?, webUser: WebUser) {
        rules.requireAlliances()
        if (status != AllianceStatus.ENDED && status != AllianceStatus.REVOKED) {
            throw FactionException(UiMessage("faction.error.alliance-end-status"))
        }
        val alliance = getEntity(id)
        if (alliance.status != AllianceStatus.SUBMITTED && alliance.status != AllianceStatus.ACTIVE) {
            throw FactionException(UiMessage("faction.error.alliance-closed"))
        }
        alliance.status = status
        alliance.endedAt = endedAt ?: SystemTime.today()
        alliance.endedReason = reason?.trim()?.ifBlank { null }
        alliance.decidedBy = webUser
        factionAllianceRepository.save(alliance)
    }

    fun updateConditions(id: Long, conditions: String?) {
        rules.requireAlliances()
        val alliance = getEntity(id)
        alliance.conditions = conditions?.trim()?.ifBlank { null }
        factionAllianceRepository.save(alliance)
    }

    @Transactional(readOnly = true)
    fun getEntity(id: Long): FactionAlliance =
        factionAllianceRepository.findByIdWithFactions(id)
            ?: throw FactionException(UiMessage("faction.error.alliance-not-found"))

    private fun loadFaction(id: Long): Faction =
        factionRepository.findById(id).orElseThrow { FactionException(UiMessage("faction.error.not-found")) }

    private fun toDto(a: FactionAlliance) = FactionAllianceDto(
        id = a.id ?: 0L,
        factionAId = a.factionA?.id,
        factionAName = a.factionA?.name ?: "—",
        factionBId = a.factionB?.id,
        factionBName = a.factionB?.name ?: "—",
        status = a.status,
        submittedAt = a.submittedAt,
        approvedAt = a.approvedAt,
        endedAt = a.endedAt,
        conditions = a.conditions,
        endedReason = a.endedReason,
        createdByName = a.createdBy?.user?.username,
    )
}
