package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.utils.Paging
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest

/**
 * Die Kennungs-Arten, die ein [FiveMUser] sammelt, in der Reihenfolge der Anzeige. Eine Stelle für
 * Präfix, Sammlung am Spieler, Suche im Repository und die Beschriftungen der Doppelt-Ansichten.
 */
internal enum class FiveMIdKind(
    val prefix: String,
    /** Schlüssel des Filters auf der Seite „Mehrere IDs“. */
    val filterKey: String,
    /** Überschrift in „geteilte IDs“ eines Spielers. */
    val sharedLabel: String,
    val ids: (FiveMUser) -> MutableSet<String>,
    val findUsers: (FiveMUserRepository, String) -> List<FiveMUser>,
) {
    LICENSE1("license:", "license1", "License1", FiveMUser::licenses1Ids, FiveMUserRepository::findUsersByLicense1Id),
    LICENSE2("license2:", "license2", "License2", FiveMUser::licenses2Ids, FiveMUserRepository::findUsersByLicense2Id),
    STEAM("steam:", "steam", "Steam", FiveMUser::steamIds, FiveMUserRepository::findUsersBySteamId),
    LIVE("live:", "live", "Live", FiveMUser::liveIds, FiveMUserRepository::findUsersByLiveId),
    XBL("xbl:", "xbl", "Xbox Live", FiveMUser::xblIds, FiveMUserRepository::findUsersByXblId),
    FIVEM("fivem:", "fivem", "FiveM", FiveMUser::fiveMIds, FiveMUserRepository::findUsersByFiveMId);

    /** Hinweis „mehrere IDs“ mit Anzahl; bei FiveM ohne, wie schon immer auf der Seite. */
    fun multipleLabel(count: Int): String = when (this) {
        LICENSE1 -> "License1: $count"
        LICENSE2 -> "License2: $count"
        STEAM -> "SteamId: $count"
        LIVE -> "LiveId: $count"
        XBL -> "XBlId: $count"
        FIVEM -> "FiveMId"
    }

    companion object {
        fun of(id: String): FiveMIdKind? = entries.firstOrNull { id.startsWith(it.prefix) }
    }
}

/**
 * Lesende Abfragen über die Kennungen der Spieler: mehrere IDs an einem Spieler, dieselbe ID an
 * mehreren Spielern. Baut [FiveMUserService] selbst.
 */
internal class FiveMUserIdLookup(
    private val repository: FiveMUserRepository,
    private val userService: UserService,
) {

    fun multipleIdsSummary(fiveMUser: FiveMUser): String? =
        FiveMIdKind.entries
            .mapNotNull { kind -> kind.ids(fiveMUser).size.takeIf { it > 1 }?.let(kind::multipleLabel) }
            .takeIf { it.isNotEmpty() }?.joinToString(", ")

    /**
     * Ohne [filter] blättert die Datenbank; mit Filter auf eine ID-Art werden alle Kandidaten geladen
     * und im Speicher geblättert.
     */
    fun usersWithMultipleIds(page: Int, size: Int, filter: String?): Pair<List<FiveMUser>, Long> {
        if (filter.isNullOrBlank()) return inPageOrder(repository.findMultipleIdsUserIds(PageRequest.of(page, size)))

        val allIds = repository.findAllMultipleIdsUserIds()
        if (allIds.isEmpty()) return Pair(emptyList(), 0L)
        val kind = FiveMIdKind.entries.firstOrNull { it.filterKey == filter.lowercase() }
        val filtered = repository.findByIdsWithUser(allIds).filter { kind == null || kind.ids(it).size > 1 }

        val total = filtered.size.toLong()
        val start = Paging.offset(page, size)
        if (start >= filtered.size) return Pair(emptyList(), total)
        return Pair(filtered.subList(start, Paging.end(start, size, filtered.size)), total)
    }

    fun usersWithSharedIds(page: Int, size: Int): Pair<List<FiveMUser>, Long> =
        inPageOrder(repository.findSharedIdsUserIds(PageRequest.of(page, size)))

    /** Die Spieler einer Seite von IDs, in der Reihenfolge der Seite. */
    private fun inPageOrder(idsPage: Page<Long>): Pair<List<FiveMUser>, Long> {
        if (idsPage.content.isEmpty()) return Pair(emptyList(), idsPage.totalElements)
        val idOrder = idsPage.content.withIndex().associate { it.value to it.index }
        val users = repository.findByIdsWithUser(idsPage.content).sortedBy { idOrder[it.id] }
        return Pair(users, idsPage.totalElements)
    }

    /** Jede geteilte Kennung der Art [kind] mit allen Spielern, die sie tragen. */
    fun sharedWithUsers(kind: FiveMIdKind, usersWithShared: List<FiveMUser>): Map<String, List<FiveMUser>> =
        usersWithShared.flatMap { kind.ids(it) }.toSet()
            .associateWith { kind.findUsers(repository, it) }
            .filterValues { it.size > 1 }

    /**
     * Alle Panel-User, deren Spieler eine der [ids] (mit Präfix, `discord:` eingeschlossen) oder der
     * [hardwareIds] trägt.
     */
    fun usersByIds(ids: List<String>, hardwareIds: List<String>): Set<User> {
        val users = mutableSetOf<User>()
        ids.forEach { id ->
            if (id.startsWith(DISCORD_PREFIX)) {
                id.removePrefix(DISCORD_PREFIX).toLongOrNull()?.let(DiscordId::orNull)
                    ?.let { userService.findByDiscordIdLongOptional(it).ifPresent { user -> users.add(user) } }
            } else {
                FiveMIdKind.of(id)?.findUsers(repository, id)?.forEach { users.add(it.user) }
            }
        }
        hardwareIds.forEach { hwid -> repository.findUsersByHardwareId(hwid).forEach { users.add(it.user) } }
        return users
    }

    /** Je ID-Art die Kennungen von [fiveMUser], die auch ein anderer Spieler trägt. */
    fun sharedIdsOf(fiveMUser: FiveMUser): Map<String, Map<String, List<FiveMUser>>> =
        FiveMIdKind.entries.associate { kind ->
            kind.sharedLabel to kind.ids(fiveMUser)
                .associateWith { kind.findUsers(repository, it) }
                .filterValues { it.size > 1 }
        }.filterValues { it.isNotEmpty() }

    private companion object {
        const val DISCORD_PREFIX = "discord:"
    }
}
