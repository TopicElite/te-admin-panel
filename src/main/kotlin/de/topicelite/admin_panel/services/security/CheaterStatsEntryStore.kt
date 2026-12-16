package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.entities.CheaterStatsEntry
import de.topicelite.admin_panel.entities.CheaterStatsRole
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import java.time.Instant
import java.time.LocalDateTime

/**
 * Pflegt `cheater_stats_entries` aus den `checkUser`-Treffern: je Server ein Eintrag, Rollen
 * kommen nur hinzu. Daraus speist sich der Fallback bei API-Ausfall.
 */
internal class CheaterStatsEntryStore(private val repository: CheaterStatsEntryRepository) {

    fun save(user: User, entries: List<CheaterStatsServerEntry>) {
        val now = utcNow()
        entries.forEach { apiEntry ->
            val existing = repository.findByUserAndServerId(user, apiEntry.serverId)
            repository.save(
                if (existing != null) refreshed(existing, apiEntry, now) else created(user, apiEntry, now)
            )
        }
    }

    private fun refreshed(entry: CheaterStatsEntry, apiEntry: CheaterStatsServerEntry, now: LocalDateTime): CheaterStatsEntry {
        entry.lastChecked = now
        parseTimestamp(apiEntry.joinedTimestamp)?.let { entry.joinedAt = it }
        val knownRoleIds = entry.roles.map { it.roleId }.toSet()
        apiEntry.roles.filter { it.roleId !in knownRoleIds }.forEach { entry.roles.add(roleOf(it, now)) }
        return entry
    }

    private fun created(user: User, apiEntry: CheaterStatsServerEntry, now: LocalDateTime) = CheaterStatsEntry(
        user = user,
        serverId = apiEntry.serverId,
        serverName = apiEntry.serverName,
        joinedAt = parseTimestamp(apiEntry.joinedTimestamp),
        roles = apiEntry.roles.map { roleOf(it, now) }.toMutableList(),
        detectedAt = now,
        lastChecked = now
    )

    private fun roleOf(role: CheaterStatsRoleEntry, now: LocalDateTime) = CheaterStatsRole(
        roleId = role.roleId,
        roleName = role.roleName,
        roleDetected = parseTimestamp(role.roleDetected) ?: now
    )

    private fun parseTimestamp(isoString: String?): LocalDateTime? {
        if (isoString.isNullOrBlank()) return null
        return try {
            SystemTime.fromInstant(Instant.parse(isoString))
        } catch (e: Exception) {
            null
        }
    }
}
