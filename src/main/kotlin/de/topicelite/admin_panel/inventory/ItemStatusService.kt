package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.time.SystemTime
import com.fasterxml.jackson.databind.node.ObjectNode
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.services.fivem.ItemDefinitionService
import de.topicelite.admin_panel.services.fivem.ItemForm
import de.topicelite.admin_panel.services.fivem.LuaData
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.LocalDateTime

/** State of one item on one server, as the page shows it. */
enum class ItemServerStatus(override val labelKey: String, val color: String) : Translatable {
    ACTIVE("inventory.db.status.active", "var(--success)"),
    WAITING("inventory.db.status.waiting", "var(--accent-yellow)"),
    CONFLICT("inventory.db.status.conflict", "var(--danger)"),
    NOT_PUBLISHED("inventory.db.status.not-published", "var(--text-muted)"),
    HAND("inventory.db.status.hand", "var(--text-secondary)"),
    FILE("inventory.db.status.file", "var(--text-secondary)"),
}

data class ItemStatusRow(
    val name: String,
    val label: String?,
    val status: ItemServerStatus,
    val revision: Int?,
    val panelItemId: Long?,
    /** Hand-made on the server, not in the panel yet, without functions: can be imported. */
    val importable: Boolean,
    val hasCode: Boolean,
    /** Why the code of the item did not load (guarded block or te_bridge's compile check); `null` = fine. */
    val codeError: String? = null,
)

/** Everything the page shows for one server. `problem` set = nothing else could be read. */
data class ItemServerView(
    val server: GameServer,
    val problem: UiMessage? = null,
    val registry: String? = null,
    val stub: String? = null,
    val publishedRevision: Int? = null,
    val appliedRevision: Int? = null,
    val loadedRevision: Int? = null,
    /** Revision the clients got with te_bridge's package at its start; `null` = none yet or an older bridge. */
    val packedRevision: Int? = null,
    val reportedAt: LocalDateTime? = null,
    val bridgeError: String? = null,
    val rows: List<ItemStatusRow> = emptyList(),
    val actions: List<BridgeAction> = emptyList(),
) {
    /** For the template: SpEL reads `map[variable]` as a text key, so no map here. */
    fun countOf(status: ItemServerStatus): Int = rows.count { it.status == status }
    val importable: List<ItemStatusRow> get() = rows.filter { it.importable }
    val usesOx: Boolean get() = registry == OX
    val needsRestart: Boolean get() = rows.any { it.status == ItemServerStatus.WAITING }

    /**
     * ox_inventory on the server loaded another revision than the clients got from te_bridge: server and players see
     * different items until the server restarts with te_bridge before ox_inventory.
     */
    val clientsDiffer: Boolean get() = usesOx && loadedRevision != null && packedRevision != null && packedRevision != loadedRevision

    companion object {
        const val OX = "ox_inventory"
    }
}

/**
 * Status of the items on a server (from `te_items`, `te_item_report` and `te_bridge_state`) and the one-time
 * import of hand-made items into the panel (plan 2.15 „Einmaliger Import“).
 */
@Service
class ItemStatusService(
    private val databases: GameDatabases,
    private val itemRepository: ItemDefinitionRepository,
    private val itemDefinitionService: ItemDefinitionService,
    private val publications: ItemPublicationService,
) {
    fun view(server: GameServer): ItemServerView {
        publications.missingTablesMessage(server)?.let { return ItemServerView(server, problem = it) }
        val db = databases.of(server) ?: return ItemServerView(server, problem = ItemPublicationService.NO_DATABASE)
        val data = db.inTransaction { conn ->
            Snapshot(
                BridgeItemStore.items(conn, db.zone), BridgeItemStore.report(conn), BridgeItemStore.state(conn),
                BridgeItemStore.actions(conn, BridgeItemStore.AREA_ITEMS, ACTION_LIMIT, db.zone),
            )
        } ?: return ItemServerView(server, problem = UiMessage("inventory.db.error.unreadable", server.name))
        val state = data.state
        val registry = state[BridgeItemStore.STATE_REGISTRY]
        val loaded = state[BridgeItemStore.STATE_LOADED_REVISION]?.toIntOrNull()
        val packed = state[BridgeItemStore.STATE_PACKED_REVISION]?.toIntOrNull()
        // An item is active on ox_inventory only once the server and the clients have its revision.
        val inUse = if (loaded != null && packed != null) minOf(loaded, packed) else loaded
        val panelIds = itemRepository.findAll().associate { it.name to it.id }
        return ItemServerView(
            server = server,
            registry = registry,
            stub = state[BridgeItemStore.STATE_STUB],
            publishedRevision = state[BridgeItemStore.STATE_PUBLISHED_REVISION]?.toIntOrNull(),
            appliedRevision = state[BridgeItemStore.STATE_APPLIED_REVISION]?.toIntOrNull(),
            loadedRevision = loaded,
            packedRevision = packed,
            reportedAt = state[BridgeItemStore.STATE_REPORTED_AT]?.toLongOrNull()
                ?.let { SystemTime.fromInstant(Instant.ofEpochSecond(it)) },
            bridgeError = state[BridgeItemStore.STATE_ERROR],
            rows = rows(data.items, data.report, panelIds, registry == ItemServerView.OX, inUse),
            actions = data.actions,
        )
    }

    fun action(server: GameServer, id: Int): BridgeAction? =
        databases.of(server)?.let { db -> db.inTransaction { conn -> BridgeItemStore.action(conn, id, db.zone) } }

    /**
     * Takes the chosen hand-made items of [server] into the panel as drafts. Items with functions, names the
     * panel does not allow and names it already has are left out; so are items with further fields when the
     * user may not edit raw Lua (they would lose those fields). Returns the message for the page.
     */
    fun import(server: GameServer, names: Collection<String>, actor: WebUser, canEditRawLua: Boolean): ItemDbResult {
        val db = databases.of(server) ?: return ItemDbResult(false, ItemPublicationService.NO_DATABASE)
        val report = db.inTransaction(BridgeItemStore::report)?.associateBy { it.name }
            ?: return ItemDbResult(false, UiMessage("inventory.db.error.unreadable", server.name))
        val imported = mutableListOf<String>()
        val refused = mutableListOf<UiMessage>()
        names.distinct().sorted().forEach { name ->
            val reason = importProblem(name, report[name], canEditRawLua)
            if (reason != null) {
                refused += UiMessage("inventory.db.import.refused-item", name, reason)
                return@forEach
            }
            val form = formOf(name, report.getValue(name))
            // The service's own validation text (shared with the API) goes through as it is.
            runCatching { itemDefinitionService.create(form, actor, canEditRawLua) }
                // Already on the server: its first deploy request is a change, not something new
                .onSuccess { itemDefinitionService.markPublishedOnce(it); imported += name }
                .onFailure { refused += UiMessage("inventory.db.import.refused-item", name, it.message.orEmpty()) }
        }
        val importedText = if (imported.isEmpty()) UiMessage("inventory.db.import.result", imported.size)
            else UiMessage("inventory.db.import.result-names", imported.size, imported.joinToString())
        val text = if (refused.isEmpty()) importedText else UiMessage("inventory.db.import.result-refused", importedText, refused)
        return ItemDbResult(imported.isNotEmpty() || refused.isEmpty(), text)
    }

    private fun importProblem(name: String, reported: ReportedItem?, canEditRawLua: Boolean): UiMessage? = when {
        reported == null || !reported.inHandFile -> UiMessage("inventory.db.import.reason.not-hand")
        reported.hasCode -> UiMessage("inventory.db.import.reason.has-code")
        itemRepository.existsByName(name) -> UiMessage("inventory.db.import.reason.exists")
        !name.matches(ItemDefinitionService.ITEM_NAME) -> UiMessage("inventory.db.import.reason.name")
        !canEditRawLua && !extraFields(name, reported).isEmpty -> UiMessage("inventory.db.import.reason.raw-lua")
        else -> null
    }

    private fun extraFields(name: String, reported: ReportedItem) =
        BridgeItemMapper.fromFields(name, BridgeItemJson.readObject(reported.definition)).data

    /** The reported definition as a form: columns as fields, everything else as raw Lua (plain data). */
    private fun formOf(name: String, reported: ReportedItem): ItemForm {
        val item = BridgeItemMapper.fromFields(name, BridgeItemJson.readObject(reported.definition), reported.label ?: name)
        // A different image file stays in client.image of the raw Lua; the panel's own image field is the upload.
        val data = item.data.deepCopy()
        item.image?.takeIf { it != "$name.png" }?.let { image ->
            ((data.get("client") as? ObjectNode) ?: data.putObject("client")).put("image", image)
        }
        val raw = data.takeIf { !it.isEmpty }?.let { LuaData.renderFields(it).trimEnd() }
        return ItemForm(
            name = name,
            label = item.label,
            weight = item.weight,
            stackable = item.stackable,
            closeOnUse = item.closeOnUse,
            description = item.description,
            degradeMinutes = item.degrade,
            rawLua = raw,
            consumable = false,
            consumeType = null,
            consumeStatus = null,
            consumeProp = null,
            consumeRemove = true,
            consumeAnimOverride = null,
        )
    }

    private fun rows(
        items: List<StoredItem>,
        report: List<ReportedItem>,
        panelIds: Map<String, Long?>,
        ox: Boolean,
        loadedRevision: Int?,
    ): List<ItemStatusRow> {
        val stored = items.associateBy { it.item.name }
        val reported = report.associateBy { it.name }
        val names = (stored.keys + reported.keys + panelIds.keys).toSortedSet()
        return names.map { name ->
            val s = stored[name]
            val r = reported[name]
            ItemStatusRow(
                name = name,
                label = s?.item?.label ?: r?.label,
                status = statusOf(s, r, panelIds.containsKey(name), ox, loadedRevision),
                revision = s?.revision,
                panelItemId = panelIds[name],
                importable = r != null && r.inHandFile && !r.hasCode && s == null && !panelIds.containsKey(name),
                hasCode = r?.hasCode == true,
                codeError = r?.codeError,
            )
        }
    }

    private fun statusOf(s: StoredItem?, r: ReportedItem?, inPanel: Boolean, ox: Boolean, loadedRevision: Int?): ItemServerStatus {
        if (s == null) {
            return when {
                r?.inHandFile == true -> ItemServerStatus.HAND
                r?.inPanelFile == true -> ItemServerStatus.FILE
                inPanel -> ItemServerStatus.NOT_PUBLISHED
                else -> ItemServerStatus.HAND
            }
        }
        if (r != null && (r.inHandFile || r.inPanelFile)) return ItemServerStatus.CONFLICT
        val live = r != null && r.registered && r.label == s.item.label && r.weight == s.item.weight &&
            (r.stackable == null || r.stackable == s.item.stackable) && (r.closeOnUse == null || r.closeOnUse == s.item.closeOnUse)
        // ox_inventory compares only the columns at runtime; the revision of the loaded file covers the rest.
        val loaded = !ox || (loadedRevision != null && loadedRevision >= s.revision)
        return if (live && loaded) ItemServerStatus.ACTIVE else ItemServerStatus.WAITING
    }

    private data class Snapshot(
        val items: List<StoredItem>,
        val report: List<ReportedItem>,
        val state: Map<String, String>,
        val actions: List<BridgeAction>,
    )

    private companion object {
        const val ACTION_LIMIT = 10
    }
}
