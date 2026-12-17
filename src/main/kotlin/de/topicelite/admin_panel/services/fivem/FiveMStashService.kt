package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameStash
import de.topicelite.admin_panel.gameschema.GameStashRepository
import de.topicelite.admin_panel.gameschema.StashFilter
import de.topicelite.admin_panel.gameschema.StashLink
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.StashDetail
import de.topicelite.admin_panel.models.fiveMDatabase.StashListItem
import de.topicelite.admin_panel.models.fiveMDatabase.StashPresence
import de.topicelite.admin_panel.models.fiveMDatabase.StashRemoveResult
import de.topicelite.admin_panel.utils.Paging
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Stashes from the game database (ox_inventory, schema entity `stash`): search, view, remove items.
 *
 * A row is unique by `(owner, name)`. `owner` is blank (`''` or `NULL`) for shared stashes, the
 * character id for personal ones. Player inventories and trunks are **not** here
 * (`character.inventory`, `vehicle.trunk/glovebox`).
 *
 * ## Why removal goes through the FiveM server
 * ox_inventory keeps an open stash in memory and writes it back on its next save, so an `UPDATE`
 * behind the game's back would be lost. Unlike trunks (`stored = 1`) or player inventories
 * (`active_char`), **no column** tells whether a stash is loaded. So [removeItem] asks the server
 * first ([FiveMApiService.stashRemoveItem]) and writes itself only when the stash is not in memory
 * or the server is not running.
 *
 * ## The view is the saved state
 * The table is always what is read. A stash in use may already look different in game; after a live
 * removal the page still shows the item until ox_inventory has saved. Hence the Lua side checks the
 * item name in the slot against the live state.
 */
@Service
class FiveMStashService(
    private val stashes: GameStashRepository,
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val fiveMApiService: FiveMApiService,
) {
    private val logger = LoggerFactory.getLogger(FiveMStashService::class.java)

    companion object {
        const val LINKED_CHAR = "char"
        const val LINKED_NONE = "none"
        private val LAST_UPDATED = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }

    /**
     * @param name part of the stash name
     * @param ownerName part of "first last" of the owning character
     * @param item **exact** item name; searches the saved content
     * @param linked [LINKED_CHAR] = only character stashes, [LINKED_NONE] = only shared ones
     */
    fun searchPaged(
        page: Int, size: Int,
        name: String?, ownerName: String?, item: String?, linked: String?,
    ): Pair<List<StashListItem>, Long> {
        val link = when (linked) {
            LINKED_CHAR -> StashLink.CHARACTER
            LINKED_NONE -> StashLink.SHARED
            else -> null
        }
        val filter = StashFilter(name = name, ownerName = ownerName, item = item, link = link)
        val total = stashes.count(filter) ?: 0L
        val items = stashes.search(filter, size, Paging.offset(page, size)).orEmpty().map(::listItem)
        return Pair(items, total)
    }

    fun stashesOfOwner(id: CharacterId): List<StashListItem> = stashes.ownedBy(id.value).orEmpty().map(::listItem)

    /**
     * Per stash name: is there a shared row, how many personal ones? Keyed by the given name; the
     * column compares case-insensitively, so this does too.
     *
     * @return `null` when the game database is unreachable; names without a row are missing from the map
     */
    fun presenceByNames(names: Collection<String>): Map<String, StashPresence>? {
        val wanted = names.filter { it.isNotBlank() }.distinct()
        if (wanted.isEmpty()) return emptyMap()
        val rows = buildMap<String, StashPresence> {
            for (row in stashes.presence(wanted) ?: return null) {
                val key = row.name.lowercase()
                val prev = get(key)
                val cur = StashPresence(row.sharedRow, row.ownerRows)
                put(key, if (prev == null) cur else StashPresence(prev.sharedRow || cur.sharedRow, prev.ownerRows + cur.ownerRows))
            }
        }
        return wanted.mapNotNull { n -> rows[n.lowercase()]?.let { n to it } }.toMap()
    }

    fun getStash(name: String, owner: String): StashDetail? {
        val stash = stashes.find(name, owner) ?: return null
        val itemLabels = fiveMCharacterService.loadItemLabels()
        return StashDetail(
            name = stash.name,
            owner = stash.owner,
            ownerName = stash.ownerName,
            items = fiveMCharacterService.parseInventoryJson(stash.data, itemLabels).sortedBy { it.slot },
            lastUpdated = lastUpdatedOf(stash),
        )
    }

    /**
     * Removes [count] from [slot]: live via the FiveM server when the stash is loaded, otherwise
     * directly in the table.
     *
     * @param expectedItem item name the UI showed in this slot; if something else is there now,
     *   nothing is removed.
     */
    fun removeItem(name: String, owner: String, slot: Int, count: Int, expectedItem: String): StashRemoveResult {
        if (count < 1) return StashRemoveResult(false, UiMessage("fivem.stash.remove.count"))
        if (expectedItem.isBlank()) return StashRemoveResult(false, UiMessage("fivem.stash.remove.no-item"))

        return when (val call = fiveMApiService.stashRemoveItem(name, owner, slot, count, expectedItem)) {
            is StashRemoveCallResult.Removed -> StashRemoveResult(
                success = true,
                message = UiMessage("fivem.stash.remove.live", call.count, expectedItem),
                itemName = expectedItem, count = call.count, live = true,
            )
            is StashRemoveCallResult.NotLoaded -> removeInDatabase(name, owner, slot, count, expectedItem, serverDown = false)
            is StashRemoveCallResult.Unreachable -> removeInDatabase(name, owner, slot, count, expectedItem, serverDown = true)
            is StashRemoveCallResult.Rejected -> StashRemoveResult(false, UiMessage("fivem.common.text", call.reason))
            is StashRemoveCallResult.RouteMissing -> StashRemoveResult(false, UiMessage("fivem.stash.remove.route-missing"))
            is StashRemoveCallResult.Uncertain -> StashRemoveResult(false, UiMessage("fivem.stash.remove.uncertain", call.reason))
        }
    }

    /**
     * Writes `ox_inventory.data` directly. Only call when the stash is **not** in ox_inventory's memory.
     *
     * The `AND data = ?` guards against a stash loaded and saved between read and write: then the
     * UPDATE hits no row and nothing is overwritten.
     */
    private fun removeInDatabase(
        name: String, owner: String, slot: Int, count: Int, expectedItem: String, serverDown: Boolean,
    ): StashRemoveResult {
        val json = stashes.find(name, owner)?.data
            ?: return StashRemoveResult(false, UiMessage("fivem.stash.remove.not-found"))

        val inSlot = inventoryItemNameAtSlot(json, slot)
        if (inSlot != expectedItem) {
            return StashRemoveResult(
                false,
                if (inSlot == null) UiMessage("fivem.stash.remove.slot-empty", slot, expectedItem)
                else UiMessage("fivem.stash.remove.slot-changed", slot, inSlot, expectedItem),
            )
        }
        val available = fiveMCharacterService.parseInventoryJson(json, emptyMap())
            .firstOrNull { it.slot == slot }?.count ?: count
        val removed = minOf(count, available)

        val updated = fiveMCharacterService.modifyInventoryJson(json, slot, removed)
            ?: return StashRemoveResult(false, UiMessage("fivem.stash.remove.unreadable"))
        val rows = stashes.replaceData(name, owner, json, updated) ?: -1
        if (rows <= 0) {
            logger.warn("[STASH] Stash '{}' (owner '{}'): UPDATE hit {} rows — content changed in the meantime?", name, owner, rows)
            return StashRemoveResult(false, UiMessage("fivem.stash.remove.changed"))
        }
        return StashRemoveResult(
            success = true,
            message = UiMessage(if (serverDown) "fivem.stash.remove.db.server-down" else "fivem.stash.remove.db", removed, expectedItem),
            itemName = expectedItem, count = removed, live = false,
        )
    }

    private fun listItem(stash: GameStash) = StashListItem(
        name = stash.name,
        owner = stash.owner,
        ownerName = stash.ownerName,
        itemCount = stash.itemCount,
        lastUpdated = lastUpdatedOf(stash),
    )

    /** Read as text (game database wall clock), then converted to UTC. */
    private fun lastUpdatedOf(stash: GameStash): LocalDateTime? =
        stash.lastUpdated?.let { runCatching { LocalDateTime.parse(it.take(19), LAST_UPDATED) }.getOrNull() }
            ?.let(fiveMMySQLService::utc)
}
