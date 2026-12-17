package de.topicelite.admin_panel.services.fivem

import java.sql.Connection

/** Verification scan of a number change across the whole schema. Built by [FiveMPhoneNumberService]. */
internal class PhoneNumberScan(private val fiveMMySQLService: FiveMMySQLService) {

    /**
     * Searches [number] in every column that can hold a phone number at all (`varchar`/`char`, length
     * [SCAN_MIN_COLUMN_WIDTH]–[SCAN_MAX_COLUMN_WIDTH]) and returns the hits as `table.column`.
     *
     * Runs on the transaction connection and so sees the uncommitted changes. The scan deliberately covers the
     * **whole** schema instead of the known cascade: only that way a table added by an LB-Phone update shows up.
     *
     * For short numbers the lower width limit makes the difference between "works" and "always rolls back", see
     * [SCAN_MIN_COLUMN_WIDTH].
     */
    fun columnsHolding(conn: Connection, number: String): Set<String> {
        val minWidth = maxOf(number.length, SCAN_MIN_COLUMN_WIDTH)
        val columns: List<Pair<String, String>> = fiveMMySQLService.onQuery(
            """
            SELECT TABLE_NAME, COLUMN_NAME
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND DATA_TYPE IN ('varchar', 'char')
              AND CHARACTER_MAXIMUM_LENGTH BETWEEN $minWidth AND $SCAN_MAX_COLUMN_WIDTH
            """.trimIndent()
        ) { rs ->
            buildList {
                while (rs.next()) {
                    val table = rs.getString(1) ?: continue
                    val column = rs.getString(2) ?: continue
                    if (fiveMMySQLService.usableNames(table, column)) add(table to column)
                }
            }
        } ?: return emptySet()

        val hits = mutableSetOf<String>()
        for (batch in columns.chunked(SCAN_BATCH_SIZE)) {
            val union = batch.joinToString(" UNION ALL ") { (table, column) ->
                "SELECT '$table.$column' AS col, COUNT(*) AS cnt FROM `$table` WHERE `$column` = ?"
            }
            val sql = "SELECT col FROM ($union) scan WHERE cnt > 0"
            val params = Array<Any?>(batch.size) { number }
            fiveMMySQLService.queryOn(conn, sql, *params) { rs ->
                while (rs.next()) rs.getString("col")?.let { hits.add(it) }
            }
        }
        return hits
    }

    companion object {
        /**
         * Lower limit of the column width in the scan.
         *
         * Every column meant to hold an LB-Phone number is at least as wide as `phone_phones.phone_number`: the foreign
         * keys on it require the same type. Without this limit a short number like `111` would pull every `varchar(3)`
         * column of the schema into the scan and hit unrelated values that happen to read `111`: the scan would report
         * leftovers and roll the change back.
         */
        const val SCAN_MIN_COLUMN_WIDTH = 10

        /** Widest column the scan still treats as a possible number column. */
        const val SCAN_MAX_COLUMN_WIDTH = 32

        /**
         * Columns per round: one statement per batch, otherwise several hundred round trips while the transaction holds
         * locks.
         */
        private const val SCAN_BATCH_SIZE = 60
    }
}
