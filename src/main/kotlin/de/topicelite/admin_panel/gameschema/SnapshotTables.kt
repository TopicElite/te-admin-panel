package de.topicelite.admin_panel.gameschema

/**
 * Snapshot and repair tables of a game database (`…backup…`, `…_bak`, `…_20260812`): they hold an old state, lock
 * nothing and stay untouched. One rule for the plate scan (as SQL `REGEXP`) and the column suggestions.
 */
object SnapshotTables {
    /** For `LOWER(TABLE_NAME) NOT REGEXP '…'` (MySQL/MariaDB) and for [isSnapshot]. */
    const val REGEX = "(backup|_bak|_20[0-9]{6})"

    private val pattern = Regex(REGEX)

    fun isSnapshot(table: String): Boolean = pattern.containsMatchIn(table.lowercase())
}
