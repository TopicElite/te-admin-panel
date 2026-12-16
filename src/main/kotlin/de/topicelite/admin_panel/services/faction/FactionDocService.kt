package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionDocEntry
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.FactionDocEntryRepository
import de.topicelite.admin_panel.repositories.FactionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

/**
 * Interne Dokumentation des Fraktionsteams — Ersatz für den Doku-Channel.
 *
 * Ein Eintrag kann **mehrere** Fraktionen betreffen (n:m); gefiltert wird über `MEMBER OF`,
 * damit die Chips am Eintrag weiterhin alle Beteiligten zeigen und nicht nur die gefilterte
 * Fraktion (siehe [FactionDocEntryRepository.findByFactionWithFactions]).
 *
 * Gelöscht wird ausschließlich weich — Doku ist Historie.
 */
@Service
@Transactional
class FactionDocService(
    private val factionDocEntryRepository: FactionDocEntryRepository,
    private val factionRepository: FactionRepository,
) {

    @Transactional(readOnly = true)
    fun getAll(filterFactionId: Long?): List<FactionDocDto> {
        val entries = if (filterFactionId != null) {
            val faction = factionRepository.findById(filterFactionId)
                .orElseThrow { FactionException(UiMessage("faction.error.not-found")) }
            factionDocEntryRepository.findByFactionWithFactions(faction)
        } else {
            factionDocEntryRepository.findAllActiveWithFactions()
        }
        return entries.map { toDto(it) }
    }

    @Transactional(readOnly = true)
    fun getForFaction(faction: Faction): List<FactionDocDto> =
        factionDocEntryRepository.findByFactionWithFactions(faction).map { toDto(it) }

    fun create(
        title: String,
        body: String,
        entryDate: LocalDate?,
        factionIds: Set<Long>,
        webUser: WebUser,
    ): FactionDocEntry {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) throw FactionException(UiMessage("faction.error.title-empty"))
        if (factionIds.isEmpty()) throw FactionException(UiMessage("faction.error.choose-faction"))
        val factions = loadFactions(factionIds)

        return factionDocEntryRepository.save(
            FactionDocEntry(
                title = trimmedTitle,
                body = body.trim(),
                entryDate = entryDate ?: SystemTime.today(),
                factions = factions.toMutableSet(),
                createdBy = webUser,
            )
        )
    }

    fun update(
        id: Long,
        title: String,
        body: String,
        entryDate: LocalDate?,
        factionIds: Set<Long>,
        webUser: WebUser,
    ) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) throw FactionException(UiMessage("faction.error.title-empty"))
        if (factionIds.isEmpty()) throw FactionException(UiMessage("faction.error.choose-faction"))
        val entry = factionDocEntryRepository.findActiveByIdWithFactions(id)
            ?: throw FactionException(UiMessage("faction.error.doc-not-found"))

        entry.title = trimmedTitle
        entry.body = body.trim()
        entry.entryDate = entryDate ?: entry.entryDate
        entry.factions.clear()
        entry.factions.addAll(loadFactions(factionIds))
        entry.editedBy = webUser
        entry.editedAt = utcNow()
        factionDocEntryRepository.save(entry)
    }

    fun softDelete(id: Long, webUser: WebUser) {
        val entry = factionDocEntryRepository.findActiveByIdWithFactions(id)
            ?: throw FactionException(UiMessage("faction.error.doc-not-found"))
        entry.deleted = true
        entry.deletedBy = webUser
        entry.deletedAt = utcNow()
        factionDocEntryRepository.save(entry)
    }

    private fun loadFactions(ids: Set<Long>): List<Faction> {
        val factions = factionRepository.findAllById(ids)
        if (factions.size != ids.size) throw FactionException(UiMessage("faction.error.faction-gone"))
        return factions
    }

    private fun toDto(e: FactionDocEntry): FactionDocDto {
        val sorted = e.factions.sortedBy { it.name }
        return FactionDocDto(
            id = e.id ?: 0L,
            title = e.title,
            body = e.body,
            entryDate = e.entryDate,
            factionIds = sorted.mapNotNull { it.id },
            factionNames = sorted.map { it.name },
            createdByName = e.createdBy?.user?.username,
            createdAt = e.createdAt,
            editedByName = e.editedBy?.user?.username,
            editedAt = e.editedAt,
        )
    }
}
