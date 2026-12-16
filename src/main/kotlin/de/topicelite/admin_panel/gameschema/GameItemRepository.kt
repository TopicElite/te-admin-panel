package de.topicelite.admin_panel.gameschema

import org.springframework.stereotype.Component

/** Item labels of the main server's game database through the mapping (entity `item`, ESX: table `items`). */
@Component
class GameItemRepository(private val sessions: GameSessions) {
    /** Item name → label; empty when the server keeps its items in Lua (not mapped), `null` when the database fails. */
    fun labels(): Map<String, String>? = sessions.onPrimary("Item-Bezeichnungen") { ItemQueries.labels(it) }
}

/** The queries behind [GameItemRepository], on any [GameSession]. */
object ItemQueries {
    private const val I = "i"

    fun labels(s: GameSession): Map<String, String> {
        val table = s.schema.table(ItemEntity) ?: return emptyMap()
        val name = s.schema.field(ItemEntity.name, I) ?: return emptyMap()
        val label = s.schema.field(ItemEntity.label, I)
        val fields = listOfNotNull(name.`as`("name"), label?.`as`("label"))
        return s.sql.select(fields).from(GameSql.table(table, I)).fetch()
            .mapNotNull { r -> r.textOf("name")?.let { n -> n to (r.textOf("label")?.takeIf(String::isNotBlank) ?: n) } }
            .toMap()
    }
}
