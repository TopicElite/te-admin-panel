package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.gameserver.update
import java.math.BigDecimal
import java.sql.Connection
import java.sql.ResultSet
import java.time.LocalDateTime

/**
 * SQL on the tables of te_economy in a game database (`te_economy/sql/te_economy.sql`, created by the resource at its
 * start). The names are fixed: the tables belong to te_economy, and its console and in-game menu write the same rows.
 * Every function takes an open connection, so that a change and its revision run in one transaction.
 *
 * A change locks the single row of `te_economy_state` first ([lockRevision]): te_economy raises the revision in the
 * same row, so a change in game and one in the panel never get the same number.
 */
object EconomyStore {
    val TABLES = listOf("te_economy_state", "te_economy_category", "te_economy_item", "te_economy_seed") + EconomyRevisions.TABLES

    fun missingTables(conn: Connection): List<String> {
        val present = conn.select("SELECT TABLE_NAME FROM information_schema.tables WHERE table_schema = DATABASE()") { rs ->
            buildSet { while (rs.next()) add(rs.getString(1).lowercase()) }
        }
        return TABLES.filter { it !in present }
    }

    /** The revision that counts and who made it. Times in the state row are UTC (`UTC_TIMESTAMP()` in te_economy). */
    fun state(conn: Connection): EconomyRevision =
        conn.select("SELECT revision, applied_at, applied_by, comment FROM te_economy_state WHERE id = 1") { rs ->
            if (rs.next()) EconomyRevision(rs.getInt(1), rs.getObject(2, LocalDateTime::class.java), rs.getString(3), rs.getString(4))
            else EconomyRevision(0, null, null, null)
        }

    fun lockRevision(conn: Connection): Int {
        conn.update("INSERT IGNORE INTO te_economy_state (id, revision) VALUES (1, 0)")
        return conn.select("SELECT revision FROM te_economy_state WHERE id = 1 FOR UPDATE") { rs -> if (rs.next()) rs.getInt(1) else 0 }
    }

    fun categories(conn: Connection): List<EconomyCategory> = conn.select(
        "SELECT `key`, label, multiplier, min_multiplier, max_multiplier, revision FROM te_economy_category ORDER BY `key`"
    ) { rs -> buildList { while (rs.next()) add(category(rs)) } }

    fun category(conn: Connection, key: String): EconomyCategory? = conn.select(
        "SELECT `key`, label, multiplier, min_multiplier, max_multiplier, revision FROM te_economy_category WHERE `key` = ?", key
    ) { rs -> if (rs.next()) category(rs) else null }

    fun prices(conn: Connection): List<EconomyPrice> = conn.select(
        "SELECT `key`, category, label, base_value, unit, min_value, max_value, resource, revision FROM te_economy_item ORDER BY `key`"
    ) { rs -> buildList { while (rs.next()) add(price(rs)) } }

    fun price(conn: Connection, key: String): EconomyPrice? = conn.select(
        "SELECT `key`, category, label, base_value, unit, min_value, max_value, resource, revision FROM te_economy_item WHERE `key` = ?", key
    ) { rs -> if (rs.next()) price(rs) else null }

    fun seeds(conn: Connection): List<EconomySeed> = conn.select(
        "SELECT `key`, category, label, base_value, unit, min_value, max_value, resource, seen_at FROM te_economy_seed ORDER BY `key`"
    ) { rs -> buildList { while (rs.next()) add(seed(rs)) } }

    fun seed(conn: Connection, key: String): EconomySeed? = conn.select(
        "SELECT `key`, category, label, base_value, unit, min_value, max_value, resource, seen_at FROM te_economy_seed WHERE `key` = ?", key
    ) { rs -> if (rs.next()) seed(rs) else null }

    /** Own prices and seeds joined by key, with their category. */
    fun catalog(conn: Connection): EconomyCatalog {
        val categories = categories(conn)
        val byKey = categories.associateBy { it.key }
        val prices = prices(conn).associateBy { it.key }
        val seeds = seeds(conn).associateBy { it.key }
        val entries = (prices.keys + seeds.keys).sorted().map { key ->
            val price = prices[key]
            val seed = seeds[key]
            EconomyEntry(key, price, seed, byKey[price?.category ?: seed!!.category])
        }
        return EconomyCatalog(state(conn), categories, entries)
    }

    /** The category row a price needs; te_economy creates it the same way for every seed (multiplier 1). */
    fun ensureCategory(conn: Connection, key: String, revision: Int) {
        conn.update("INSERT IGNORE INTO te_economy_category (`key`, label, revision) VALUES (?, ?, ?)", key, key, revision)
    }

    /** Writes the own price of [key] with the fields of [template] (its seed or its current price). */
    fun writePrice(conn: Connection, key: String, value: BigDecimal, template: EconomyPrice, revision: Int) {
        conn.update(
            """
            INSERT INTO te_economy_item (`key`, category, label, base_value, unit, min_value, max_value, resource, revision)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE category = VALUES(category), label = VALUES(label), base_value = VALUES(base_value),
              unit = VALUES(unit), min_value = VALUES(min_value), max_value = VALUES(max_value), resource = VALUES(resource),
              revision = VALUES(revision)
            """.trimIndent(),
            key, template.category, template.label.take(128), value, template.unit, template.min, template.max,
            template.resource.take(64), revision,
        )
    }

    /** Drops the own price, so the seed counts again; te_economy takes the seed back on its next load. */
    fun deletePrice(conn: Connection, key: String): Boolean {
        val deleted = conn.update("DELETE FROM te_economy_item WHERE `key` = ?", key) > 0
        conn.update("UPDATE te_economy_seed SET adopted = 0 WHERE `key` = ?", key)
        return deleted
    }

    fun writeMultiplier(conn: Connection, key: String, multiplier: BigDecimal, revision: Int): Boolean =
        conn.update("UPDATE te_economy_category SET multiplier = ?, revision = ? WHERE `key` = ?", multiplier, revision, key) > 0

    /** Raises the revision; te_economy sees the new number on its next look at this row and reloads. */
    fun writeState(conn: Connection, revision: Int, author: String, comment: String) {
        conn.update(
            "UPDATE te_economy_state SET revision = ?, applied_at = UTC_TIMESTAMP(), applied_by = ?, comment = ? WHERE id = 1",
            revision, author.take(64), comment.take(255),
        )
    }

    private fun ResultSet.decimal(column: Int): BigDecimal? = getBigDecimal(column)

    private fun category(rs: ResultSet) = EconomyCategory(
        key = rs.getString(1), label = rs.getString(2), multiplier = rs.getBigDecimal(3),
        minMultiplier = rs.getBigDecimal(4), maxMultiplier = rs.getBigDecimal(5), revision = rs.getInt(6),
    )

    private fun price(rs: ResultSet) = EconomyPrice(
        key = rs.getString(1), category = rs.getString(2), label = rs.getString(3), value = rs.getBigDecimal(4),
        unit = rs.getString(5), min = rs.decimal(6), max = rs.decimal(7), resource = rs.getString(8), revision = rs.getInt(9),
    )

    private fun seed(rs: ResultSet) = EconomySeed(
        key = rs.getString(1), category = rs.getString(2), label = rs.getString(3), value = rs.getBigDecimal(4),
        unit = rs.getString(5), min = rs.decimal(6), max = rs.decimal(7), resource = rs.getString(8),
        seenAt = rs.getObject(9, LocalDateTime::class.java),
    )
}
