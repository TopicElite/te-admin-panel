package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.gameserver.update
import de.topicelite.admin_panel.i18n.UiMessage
import java.math.BigDecimal
import java.sql.Connection
import java.time.LocalDateTime

/**
 * One value a revision changed. [Kind.PRICE]: the own price of a key, `null` = no own price (its seed counts).
 * [Kind.MULTIPLIER]: the multiplier of a category.
 */
data class EconomyChange(val kind: Kind, val key: String, val oldValue: BigDecimal?, val newValue: BigDecimal?) {
    enum class Kind(val code: String) {
        PRICE("price"),
        MULTIPLIER("multiplier");

        companion object {
            fun of(code: String?): Kind? = entries.firstOrNull { it.code == code }
        }
    }

    companion object {
        fun price(key: String, old: BigDecimal?, new: BigDecimal?) = EconomyChange(Kind.PRICE, key, old, new)
        fun multiplier(key: String, old: BigDecimal?, new: BigDecimal?) = EconomyChange(Kind.MULTIPLIER, key, old, new)
    }
}

/** A recorded change with the revision it belongs to. */
data class EconomyRecordedChange(val revision: Int, val change: EconomyChange)

/** The value a key had at a revision, for a rollback. */
data class EconomyTarget(val kind: EconomyChange.Kind, val key: String, val value: BigDecimal?)

/**
 * History of the catalogue in the game database: `te_economy_revision` (one row per revision with author and comment)
 * and `te_economy_change` (the values a revision changed, old and new). te_economy writes the same rows for its console
 * and in-game menu, so the list here shows every change, wherever it was made.
 */
object EconomyRevisions {
    val TABLES = listOf("te_economy_revision", "te_economy_change")

    /** The latest revisions, newest first. */
    fun list(conn: Connection, limit: Int = 100): List<EconomyRevision> = conn.select(
        "SELECT revision, applied_at, applied_by, comment, rollback_of FROM te_economy_revision ORDER BY revision DESC LIMIT ?", limit
    ) { rs ->
        buildList {
            while (rs.next()) {
                add(EconomyRevision(rs.getInt(1), rs.getObject(2, LocalDateTime::class.java), rs.getString(3), rs.getString(4),
                    rs.getInt(5).takeUnless { rs.wasNull() }))
            }
        }
    }

    /** Every recorded change of a revision above [revision], oldest first; `id` keeps the order inside one revision. */
    fun changesAfter(conn: Connection, revision: Int): List<EconomyRecordedChange> = conn.select(
        "SELECT revision, kind, `key`, old_value, new_value FROM te_economy_change WHERE revision > ? ORDER BY revision, id", revision
    ) { rs ->
        buildList {
            while (rs.next()) {
                val kind = EconomyChange.Kind.of(rs.getString(2)) ?: continue
                add(EconomyRecordedChange(rs.getInt(1), EconomyChange(kind, rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5))))
            }
        }
    }

    /** The latest revision above [revision] that changed this value, `null` = nobody touched it since. */
    fun lastChange(conn: Connection, kind: EconomyChange.Kind, key: String, revision: Int): EconomyRevision? = conn.select(
        """
        SELECT c.revision, r.applied_at, r.applied_by, r.comment FROM te_economy_change c
        LEFT JOIN te_economy_revision r ON r.revision = c.revision
        WHERE c.kind = ? AND c.`key` = ? AND c.revision > ? ORDER BY c.revision DESC LIMIT 1
        """.trimIndent(),
        kind.code, key, revision,
    ) { rs ->
        if (rs.next()) EconomyRevision(rs.getInt(1), rs.getObject(2, LocalDateTime::class.java), rs.getString(3), rs.getString(4)) else null
    }

    /** Revision numbers that have a row, from [from] (exclusive) up to [to] (inclusive). */
    fun recorded(conn: Connection, from: Int, to: Int): Set<Int> = conn.select(
        "SELECT revision FROM te_economy_revision WHERE revision > ? AND revision <= ?", from, to
    ) { rs -> buildSet { while (rs.next()) add(rs.getInt(1)) } }

    fun record(conn: Connection, revision: Int, author: String, comment: String, changes: List<EconomyChange>, rollbackOf: Int? = null) {
        conn.update(
            "INSERT INTO te_economy_revision (revision, applied_at, applied_by, comment, rollback_of) VALUES (?, UTC_TIMESTAMP(), ?, ?, ?)",
            revision, author.take(64), comment.take(255), rollbackOf,
        )
        changes.forEach { c ->
            conn.update(
                "INSERT INTO te_economy_change (revision, kind, `key`, old_value, new_value) VALUES (?, ?, ?, ?, ?)",
                revision, c.kind.code, c.key.take(128), c.oldValue, c.newValue,
            )
        }
    }

    /**
     * Why [target] is no rollback target at all, before the history is looked at: a number past the current
     * revision would otherwise be reported as a gap in the history, which sends the operator looking for SQL by hand.
     */
    fun unreachable(target: Int, current: Int): UiMessage? = when {
        target < 0 || target > current -> UiMessage("economy.error.no-revision", target, current)
        target == current -> UiMessage("economy.error.already-current", target)
        else -> null
    }

    /**
     * The values every key changed after [target] had at [target]: the old value of its first change after it.
     * `null` when the history between [target] and [current] has a gap (a revision without a row, e.g. one made
     * by SQL by hand), because then a value of that time is unknown.
     */
    fun targets(target: Int, current: Int, recorded: Set<Int>, after: List<EconomyRecordedChange>): List<EconomyTarget>? {
        if (target < 0 || target >= current) return null
        if ((target + 1..current).any { it !in recorded }) return null
        val first = LinkedHashMap<Pair<EconomyChange.Kind, String>, BigDecimal?>()
        after.sortedBy { it.revision }.forEach { r ->
            val id = r.change.kind to r.change.key
            if (id !in first) first[id] = r.change.oldValue
        }
        return first.map { (id, value) -> EconomyTarget(id.first, id.second, value) }
    }
}
