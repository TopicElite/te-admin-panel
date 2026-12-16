package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.gameschema.GameTestDatabases
import java.io.File
import javax.sql.DataSource

/**
 * A game database with the tables of te_bridge, created from `te_bridge/sql/items.sql` exactly the way
 * `te_bridge/server/core/schema.lua` does it (comment lines out, split at a semicolon ending a line). Running the file
 * twice must work: the bridge runs it at every start.
 */
object BridgeTestDatabase {
    private val SQL = File("te_bridge/sql/items.sql")

    val dataSource: DataSource by lazy {
        GameTestDatabases.dataSource("te_bridge").also { ds ->
            repeat(2) { statements().forEach { sql -> ds.connection.use { c -> c.createStatement().use { it.execute(sql) } } } }
        }
    }

    fun statements(): List<String> =
        SQL.readText().lines().filterNot { it.trimStart().startsWith("--") }.joinToString("\n")
            .split(Regex(";\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }

    /** Empties the tables between tests. */
    fun clear() {
        dataSource.connection.use { c ->
            c.createStatement().use { st -> listOf("te_items", "te_bridge_actions", "te_item_report", "te_bridge_state").forEach { st.execute("DELETE FROM $it") } }
        }
    }
}
