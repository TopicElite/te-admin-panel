package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.inventory.extensions.ItemExtensions
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionTarget
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Outcome of a publication, rollback or mailbox action; [message] is shown on the page, in its language. */
data class ItemDbResult(val ok: Boolean, val message: UiMessage, val publication: ItemPublication? = null)

/**
 * Publishing items into the game database of a server (database route, docs/items.md):
 * 1. the list ([BridgeItemMapper]) goes into `te_items` in one transaction, together with
 *    `items.published_revision` and an action `items.reload` in the mailbox of te_bridge;
 * 2. the publication is kept in the panel as a revision with the full list ([ItemPublication]).
 *
 * A **test server** gets everything the panel has, drafts included (like "Generate on the workshop server"); drafts become
 * TESTING. A **live server** gets exactly the list last published to a test server (by default the workshop
 * server) — what was tested goes live, not what someone edited since. TESTING and REVIEW of those names become
 * PUBLISHED.
 */
@Service
class ItemPublicationService(
    private val itemRepository: ItemDefinitionRepository,
    private val publications: ItemPublicationRepository,
    private val databases: GameDatabases,
    private val roles: GameServerRoles,
    private val extensionSettings: ItemExtensionSettings,
    private val extensions: ItemExtensions,
) {
    private val logger = LoggerFactory.getLogger(ItemPublicationService::class.java)

    /** Publishes to [target]. [source] only for a live server; `null` = the workshop server. */
    @Transactional
    fun publish(target: GameServer, source: GameServer?, comment: String?, actor: String): ItemDbResult {
        val (items, skipped) = when (target.kind) {
            GameServerKind.TEST -> {
                val all = itemRepository.findAll()
                val (mapped, notes) = BridgeItemMapper.map(all, extensionSettings.outputOptions(target))
                mapped to notes + extensionNotes(target, all)
            }
            GameServerKind.LIVE -> {
                val from = source ?: roles.server(ServerRole.WORKSHOP)
                    ?: return fail(UiMessage("inventory.db.error.no-source"))
                if (from.kind != GameServerKind.TEST) return fail(UiMessage("inventory.db.error.source-not-test"))
                val last = publications.findFirstByServerIdOrderByRevisionDesc(from.id!!)
                    ?: return fail(UiMessage("inventory.db.error.source-empty", from.name))
                // Code only where the live server allows it; otherwise the item goes with its data part only.
                val snapshot = BridgeItemJson.readSnapshot(last.snapshot)
                if (extensionSettings.codeAllowed(target)) snapshot to last.skippedItems()
                else snapshot.map { it.copy(code = null) } to last.skippedItems() + snapshot.filter { it.code != null }.map {
                    SkippedItem(it.name, "nur Datenteil — Raw-Lua mit Code ist auf ${target.name} aus")
                }
            }
        }
        val result = write(target, items, skipped, comment, actor, rollbackOf = null) ?: return dbFailure(target)
        if (result.ok) markStates(target, items.map { it.name }.toSet())
        return result
    }

    /** Publishes the list of an earlier revision of the same server again, as a new revision. */
    @Transactional
    fun rollback(target: GameServer, revision: Int, actor: String): ItemDbResult {
        val old = publications.findByServerIdAndRevision(target.id!!, revision)
            ?: return fail(UiMessage("inventory.db.error.no-revision", revision.toString(), target.name))
        return write(
            target, BridgeItemJson.readSnapshot(old.snapshot), old.skippedItems(),
            "Zurück auf Revision $revision", actor, rollbackOf = revision,
        ) ?: dbFailure(target)
    }

    /** Asks the bridge to hand `te_items` to the inventory again, or only to report ([BridgeItemStore.ACTION_REPORT]). */
    fun request(target: GameServer, action: String, actor: String): ItemDbResult {
        require(action == BridgeItemStore.ACTION_RELOAD || action == BridgeItemStore.ACTION_REPORT) { "Unknown action $action" }
        missingTablesMessage(target)?.let { return fail(it) }
        val db = databases.of(target) ?: return fail(NO_DATABASE)
        val id = db.inTransaction { conn -> BridgeItemStore.enqueue(conn, BridgeItemStore.AREA_ITEMS, action, actor) }
            ?: return dbFailure(target)
        return ItemDbResult(true, UiMessage("inventory.db.msg.requested", id.toString(), target.name))
    }

    /** `null` when the server has its game database and the tables of te_bridge, else what is missing. */
    fun missingTablesMessage(target: GameServer): UiMessage? {
        val db = databases.of(target) ?: return NO_DATABASE
        val missing = db.inTransaction(BridgeItemStore::missingTables) ?: return UiMessage("inventory.db.error.unreachable", target.name)
        if (missing.isEmpty()) return null
        return UiMessage("inventory.db.error.missing-tables", target.name, missing.joinToString())
    }

    fun history(target: GameServer): List<ItemPublication> = publications.findTop20ByServerIdOrderByRevisionDesc(target.id!!)

    private fun write(
        target: GameServer,
        items: List<BridgeItem>,
        skipped: List<SkippedItem>,
        comment: String?,
        actor: String,
        rollbackOf: Int?,
    ): ItemDbResult? {
        missingTablesMessage(target)?.let { return fail(it) }
        val db = databases.of(target) ?: return fail(NO_DATABASE)
        val lastPanel = publications.findFirstByServerIdOrderByRevisionDesc(target.id!!)?.revision ?: 0
        val outcome = db.inTransaction { conn ->
            val lastGame = BridgeItemStore.state(conn)[BridgeItemStore.STATE_PUBLISHED_REVISION]?.toIntOrNull() ?: 0
            val revision = maxOf(lastPanel, lastGame) + 1
            val write = BridgeItemStore.replaceItems(conn, items, revision)
            BridgeItemStore.setState(conn, BridgeItemStore.STATE_PUBLISHED_REVISION, revision.toString())
            val actionId = BridgeItemStore.enqueue(conn, BridgeItemStore.AREA_ITEMS, BridgeItemStore.ACTION_RELOAD, actor)
            Triple(revision, write, actionId)
        } ?: return null
        val (revision, written, actionId) = outcome
        val publication = publications.save(
            ItemPublication(
                serverId = target.id!!,
                revision = revision,
                itemCount = items.size,
                changedCount = written.changed,
                removedCount = written.removed,
                skipped = skipped.joinToString("\n") { "${it.name}: ${it.reason}" }.ifBlank { null },
                snapshot = BridgeItemJson.writeSnapshot(items),
                comment = comment?.trim()?.take(500)?.ifBlank { null },
                actionId = actionId,
                rollbackOf = rollbackOf,
                createdAt = utcNow(),
                createdBy = actor.take(128),
            )
        )
        logger.info(
            "Items published to the game database of {}: revision {}, {} items ({} changed, {} removed, {} skipped)",
            target.key, revision, items.size, written.changed, written.removed, skipped.size,
        )
        val text = UiMessage("inventory.db.msg.published", revision.toString(), target.name, items.size, written.changed, written.removed, actionId.toString())
        return ItemDbResult(
            true,
            if (skipped.isEmpty()) text else UiMessage("inventory.db.msg.published-skipped", text, skipped.size),
            publication,
        )
    }

    private fun markStates(target: GameServer, names: Set<String>) {
        val from = if (target.kind == GameServerKind.TEST) setOf(PublishState.DRAFT) else setOf(PublishState.TESTING, PublishState.REVIEW)
        val to = if (target.kind == GameServerKind.TEST) PublishState.TESTING else PublishState.PUBLISHED
        itemRepository.findAll()
            .filter { it.name in names && it.publishState in from }
            .forEach { it.publishState = to; if (to == PublishState.PUBLISHED) it.publishedOnce = true; itemRepository.save(it) }
    }

    /**
     * Notes switched-off extensions that would put values into the item itself (consumption through ox_inventory) in
     * the history. Extensions with a file of their own do not go through the game database but through "Generate on
     * the workshop server".
     */
    private fun extensionNotes(target: GameServer, items: List<ItemDefinition>): List<SkippedItem> {
        val enabled = extensionSettings.enabled(target)
        val covered = extensions.all.filter { it.key in enabled }.flatMap { it.sections }.toSet()
        return extensions.all
            .filter { it.target is ItemExtensionTarget.Item && it.key !in enabled }
            .filter { ext -> ext.sections.none(covered::contains) }
            .mapNotNull { ext ->
                val count = items.count(ext::uses)
                if (count == 0) null else SkippedItem("Erweiterung ${ext.key}", "auf ${target.name} aus, Werte von $count Item(s) nicht übertragen")
            }
    }

    private fun ItemPublication.skippedItems(): List<SkippedItem> =
        skippedLines.map { SkippedItem(it.substringBefore(": "), it.substringAfter(": ", "")) }

    private fun fail(message: UiMessage) = ItemDbResult(false, message)

    private fun dbFailure(target: GameServer) = fail(UiMessage("inventory.db.error.write-failed", target.name))

    companion object {
        val NO_DATABASE = UiMessage("inventory.db.error.no-database")
    }
}
