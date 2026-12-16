package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.gameserver.update
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement
import java.time.LocalDateTime
import java.time.ZoneId

/** A row of `te_items` with the revision of its last change. */
data class StoredItem(val item: BridgeItem, val revision: Int, val updatedAt: LocalDateTime?)

/** A row of `te_item_report`: what the running inventory knows about one name. */
data class ReportedItem(
    val name: String,
    val registered: Boolean,
    val inHandFile: Boolean,
    val inPanelFile: Boolean,
    val inBridge: Boolean,
    val label: String?,
    val weight: Int?,
    val stackable: Boolean?,
    val closeOnUse: Boolean?,
    val description: String?,
    val definition: String?,
    val hasCode: Boolean,
    /** Why the code of the item did not load (syntax check of te_bridge or the guarded block in ox_inventory). */
    val codeError: String? = null,
)

/** A row of `te_bridge_actions`. */
data class BridgeAction(
    val id: Int,
    val area: String,
    val action: String,
    val actor: String?,
    val status: String,
    val result: String?,
    val createdAt: LocalDateTime?,
    val doneAt: LocalDateTime?,
) {
    val pending: Boolean get() = status == PENDING

    companion object {
        const val PENDING = "pending"
    }
}

/** What a publication changed in `te_items`. */
data class ItemWrite(val changed: Int, val removed: Int)

/**
 * SQL on the tables of te_bridge in a game database (`te_bridge/sql/items.sql`, created by the bridge at its
 * start). All names are fixed: the tables belong to the bridge, there is no schema mapping (plan 2.15). Every
 * function takes an open connection, so that a publication runs in one transaction.
 */
object BridgeItemStore {
    const val AREA_ITEMS = "items"
    const val ACTION_RELOAD = "reload"
    const val ACTION_REPORT = "report"

    const val STATE_PUBLISHED_REVISION = "items.published_revision"
    const val STATE_LOADED_REVISION = "items.loaded_revision"
    /** Revision of `generated/ox_items.lua` when te_bridge started: what the clients got (files {}). */
    const val STATE_PACKED_REVISION = "items.packed_revision"
    const val STATE_APPLIED_REVISION = "items.applied_revision"
    const val STATE_REGISTRY = "items.registry"
    const val STATE_STUB = "items.stub"
    const val STATE_REPORTED_AT = "items.reported_at"
    const val STATE_ERROR = "items.error"

    val TABLES = listOf("te_items", "te_bridge_actions", "te_item_report", "te_bridge_state")

    /** Columns added after the first version of the tables (te_bridge adds them at its start, schema.lua). */
    val COLUMNS = listOf("te_items" to "code", "te_item_report" to "code_error")

    /**
     * The tables of the bridge that are missing (case-insensitive, like MySQL on Windows), and added columns as
     * `table.column` — both mean the bridge on the server is older than the panel.
     */
    fun missingTables(conn: Connection): List<String> {
        val present = conn.select("SELECT TABLE_NAME FROM information_schema.tables WHERE table_schema = DATABASE()") { rs ->
            buildSet { while (rs.next()) add(rs.getString(1).lowercase()) }
        }
        val missing = TABLES.filter { it !in present }
        if (missing.isNotEmpty()) return missing
        val columns = conn.select(
            "SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.columns WHERE table_schema = DATABASE() AND TABLE_NAME IN ('te_items', 'te_item_report')"
        ) { rs -> buildSet { while (rs.next()) add(rs.getString(1).lowercase() + "." + rs.getString(2).lowercase()) } }
        return COLUMNS.map { (t, c) -> "$t.$c" }.filter { it !in columns }
    }

    /** [zone] = zone of the game database ([GameDatabase.zone]); times come back as UTC (`docs/configuration.md#time-zone`). */
    fun items(conn: Connection, zone: ZoneId): List<StoredItem> = conn.select(
        "SELECT name, label, weight, stackable, close_on_use, description, degrade, image, data, code, revision, updated_at FROM te_items ORDER BY name"
    ) { rs ->
        buildList {
            while (rs.next()) {
                add(
                    StoredItem(
                        item = BridgeItem(
                            name = rs.getString("name"),
                            label = rs.getString("label"),
                            weight = rs.getInt("weight"),
                            stackable = rs.getBoolean("stackable"),
                            closeOnUse = rs.getBoolean("close_on_use"),
                            description = rs.getString("description"),
                            degrade = rs.intOrNull("degrade"),
                            image = rs.getString("image"),
                            data = BridgeItemJson.readObject(rs.getString("data")),
                            code = rs.getString("code")?.takeIf { it.isNotBlank() },
                        ),
                        revision = rs.getInt("revision"),
                        updatedAt = rs.getObject("updated_at", LocalDateTime::class.java)?.let { SystemTime.fromZone(it, zone) },
                    )
                )
            }
        }
    }

    /**
     * Makes `te_items` hold exactly [items]: new and changed rows get [revision], unchanged rows keep theirs,
     * rows that are not in [items] are deleted.
     */
    fun replaceItems(conn: Connection, items: List<BridgeItem>, revision: Int): ItemWrite {
        // Only the item fields are compared here, the times do not matter
        val current = items(conn, SystemTime.UTC).associateBy { it.item.name }
        val wanted = items.associateBy { it.name }
        var changed = 0
        items.forEach { item ->
            val existing = current[item.name]
            if (existing != null && existing.item.sameAs(item)) return@forEach
            conn.update(
                """
                INSERT INTO te_items (name, label, weight, stackable, close_on_use, description, degrade, image, data, code, revision)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE label = VALUES(label), weight = VALUES(weight), stackable = VALUES(stackable),
                    close_on_use = VALUES(close_on_use), description = VALUES(description), degrade = VALUES(degrade),
                    image = VALUES(image), data = VALUES(data), code = VALUES(code), revision = VALUES(revision)
                """.trimIndent(),
                item.name, item.label, item.weight, item.stackable, item.closeOnUse, item.description, item.degrade,
                item.image, item.dataJson(), item.code, revision,
            )
            changed++
        }
        val removed = current.keys.filter { it !in wanted }
        removed.forEach { conn.update("DELETE FROM te_items WHERE name = ?", it) }
        return ItemWrite(changed, removed.size)
    }

    fun report(conn: Connection): List<ReportedItem> = conn.select(
        """
        SELECT name, registered, in_hand_file, in_panel_file, in_bridge, label, weight, stackable, close_on_use,
               description, definition, has_code, code_error
        FROM te_item_report ORDER BY name
        """.trimIndent()
    ) { rs ->
        buildList {
            while (rs.next()) {
                add(
                    ReportedItem(
                        name = rs.getString("name"),
                        registered = rs.getBoolean("registered"),
                        inHandFile = rs.getBoolean("in_hand_file"),
                        inPanelFile = rs.getBoolean("in_panel_file"),
                        inBridge = rs.getBoolean("in_bridge"),
                        label = rs.getString("label"),
                        weight = rs.intOrNull("weight"),
                        stackable = rs.booleanOrNull("stackable"),
                        closeOnUse = rs.booleanOrNull("close_on_use"),
                        description = rs.getString("description"),
                        definition = rs.getString("definition"),
                        hasCode = rs.getBoolean("has_code"),
                        codeError = rs.getString("code_error")?.takeIf { it.isNotBlank() },
                    )
                )
            }
        }
    }

    fun state(conn: Connection): Map<String, String> =
        conn.select("SELECT state_key, state_value FROM te_bridge_state") { rs ->
            buildMap { while (rs.next()) rs.getString(2)?.let { put(rs.getString(1), it) } }
        }

    fun setState(conn: Connection, key: String, value: String?) {
        conn.update(
            "INSERT INTO te_bridge_state (state_key, state_value) VALUES (?, ?) ON DUPLICATE KEY UPDATE state_value = VALUES(state_value)",
            key, value,
        )
    }

    /**
     * Leaves an action in the mailbox and returns its id. A pending action of the same kind is reused: the
     * bridge reads the whole table anyway, a second reload in the queue would only repeat the first.
     */
    fun enqueue(conn: Connection, area: String, action: String, actor: String): Int {
        conn.select(
            "SELECT id FROM te_bridge_actions WHERE area = ? AND action = ? AND status = 'pending' ORDER BY id LIMIT 1",
            area, action,
        ) { rs -> if (rs.next()) rs.getInt(1) else null }?.let { return it }
        return conn.prepareStatement(
            "INSERT INTO te_bridge_actions (area, action, actor) VALUES (?, ?, ?)",
            Statement.RETURN_GENERATED_KEYS,
        ).use { ps ->
            ps.setString(1, area)
            ps.setString(2, action)
            ps.setString(3, actor.take(120))
            ps.executeUpdate()
            ps.generatedKeys.use { keys -> keys.next(); keys.getInt(1) }
        }
    }

    fun actions(conn: Connection, area: String, limit: Int, zone: ZoneId): List<BridgeAction> = conn.select(
        "SELECT id, area, action, actor, status, result, created_at, done_at FROM te_bridge_actions WHERE area = ? ORDER BY id DESC LIMIT ?",
        area, limit,
    ) { rs -> readActions(rs, zone) }

    fun action(conn: Connection, id: Int, zone: ZoneId): BridgeAction? = conn.select(
        "SELECT id, area, action, actor, status, result, created_at, done_at FROM te_bridge_actions WHERE id = ?",
        id,
    ) { rs -> readActions(rs, zone).firstOrNull() }

    private fun readActions(rs: ResultSet, zone: ZoneId): List<BridgeAction> = buildList {
        while (rs.next()) {
            add(
                BridgeAction(
                    id = rs.getInt("id"),
                    area = rs.getString("area"),
                    action = rs.getString("action"),
                    actor = rs.getString("actor"),
                    status = rs.getString("status"),
                    result = rs.getString("result"),
                    createdAt = rs.getObject("created_at", LocalDateTime::class.java)?.let { SystemTime.fromZone(it, zone) },
                    doneAt = rs.getObject("done_at", LocalDateTime::class.java)?.let { SystemTime.fromZone(it, zone) },
                )
            )
        }
    }

    private fun ResultSet.intOrNull(column: String): Int? = getInt(column).takeUnless { wasNull() }
    private fun ResultSet.booleanOrNull(column: String): Boolean? = getBoolean(column).takeUnless { wasNull() }
}
