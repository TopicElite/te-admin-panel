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
 * Lager aus der Game-DB (ox_inventory, Entität `stash` der Schema-Zuordnung, gelesen über
 * [GameStashRepository]): suchen, ansehen, Items entfernen.
 *
 * Eine Zeile ist über `(owner, name)` eindeutig. `owner` ist bei geteilten Lagern leer (`''` oder
 * `NULL`), bei persönlichen die Charakter-Kennung. Spielerinventare und Kofferräume stehen **nicht**
 * hier (`character.inventory`, `vehicle.trunk/glovebox`).
 *
 * ## Warum Entfernen über den FiveM-Server läuft
 * ox_inventory hält ein geöffnetes Lager im Speicher und schreibt es beim nächsten Speicherlauf
 * zurück. Ein `UPDATE` am Spiel vorbei wäre dann wieder weg — und anders als beim Kofferraum
 * (`stored = 1`) oder beim Spielerinventar (`active_char`) verrät **keine Spalte**, ob ein Lager
 * gerade geladen ist. Deshalb fragt [removeItem] zuerst den Server
 * ([FiveMApiService.stashRemoveItem]) und schreibt nur dann selbst, wenn das Lager nicht im
 * Speicher liegt oder der Server gar nicht läuft.
 *
 * ## Die Ansicht ist der gespeicherte Stand
 * Gelesen wird immer die Tabelle. Ein Lager, das gerade benutzt wird, kann im Spiel schon anders
 * aussehen; nach einem Live-Entfernen zeigt die Seite das Item noch, bis ox_inventory gespeichert
 * hat. Die Lua-Seite prüft deshalb den Item-Namen im Slot gegen den Live-Stand.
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
     * @param name Teil des Lagernamens
     * @param ownerName Teil von „Vorname Nachname" des Besitzer-Charakters
     * @param item **exakter** Item-Name; sucht im gespeicherten Inhalt
     * @param linked [LINKED_CHAR] = nur Lager eines Charakters, [LINKED_NONE] = nur geteilte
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

    /** Alle Lager, die einem Charakter gehören — für die Charakterseite. */
    fun stashesOfOwner(id: CharacterId): List<StashListItem> = stashes.ownedBy(id.value).orEmpty().map(::listItem)

    /**
     * Zu jedem Lagernamen: gibt es die geteilte Zeile, wie viele persönliche? Für die Links im Reiter
     * „Standorte" der Job-Seite. Schlüssel ist der übergebene Name; die Spalte vergleicht ohne
     * Groß-/Kleinschreibung, deshalb auch hier.
     *
     * @return `null`, wenn die Game-DB nicht erreichbar ist; Namen ohne Zeile fehlen in der Map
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
     * Entfernt [count] Stück aus [slot] — live über den FiveM-Server, wenn das Lager geladen ist,
     * sonst direkt in der Tabelle.
     *
     * @param expectedItem Item-Name, den die Oberfläche in diesem Slot gezeigt hat. Liegt dort
     *   inzwischen etwas anderes, wird nichts entfernt.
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
     * Schreibt direkt in `ox_inventory.data`. Nur aufrufen, wenn das Lager **nicht** im Speicher
     * von ox_inventory liegt.
     *
     * Das `AND data = ?` ist die Absicherung gegen ein Lager, das zwischen Lesen und Schreiben
     * geladen und gespeichert wurde: dann trifft das UPDATE keine Zeile und es wird nichts
     * überschrieben.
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

    /** Als Text gelesen (Wanduhr der Game-DB), dann nach UTC umgerechnet (`docs/configuration.md#time-zone`). */
    private fun lastUpdatedOf(stash: GameStash): LocalDateTime? =
        stash.lastUpdated?.let { runCatching { LocalDateTime.parse(it.take(19), LAST_UPDATED) }.getOrNull() }
            ?.let(fiveMMySQLService::utc)
}
