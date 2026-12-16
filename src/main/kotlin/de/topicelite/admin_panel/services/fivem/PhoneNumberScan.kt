package de.topicelite.admin_panel.services.fivem

import java.sql.Connection

/** Verifikations-Scan des Nummernwechsels über das ganze Schema. Baut [FiveMPhoneNumberService] selbst. */
internal class PhoneNumberScan(private val fiveMMySQLService: FiveMMySQLService) {

    /**
     * Sucht [number] in allen Spalten, die eine Telefonnummer überhaupt tragen können
     * (`varchar`/`char`, Länge [SCAN_MIN_COLUMN_WIDTH]–[SCAN_MAX_COLUMN_WIDTH]), und liefert die Fundstellen als
     * `tabelle.spalte`.
     *
     * Läuft auf der Transaktions-Connection und sieht damit die noch nicht committeten Änderungen.
     * Der Scan geht bewusst über das **ganze** Schema statt über die bekannte Kaskade: nur so fällt
     * eine Tabelle auf, die ein LB-Phone-Update neu mitgebracht hat.
     *
     * Die Untergrenze der Spaltenbreite ist bei kurzen Nummern der Unterschied zwischen „läuft" und
     * „rollt immer zurück" — siehe [SCAN_MIN_COLUMN_WIDTH].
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
         * Untergrenze der Spaltenbreite im Scan.
         *
         * Jede Spalte, die eine LB-Phone-Nummer tragen soll, ist mindestens so breit wie
         * `phone_phones.phone_number` — die Fremdschlüssel darauf verlangen denselben Typ. Ohne
         * diese Untergrenze zöge eine kurze Nummer wie `111` jede `varchar(3)`-Spalte des Schemas
         * in den Scan und träfe dort auf fremde Werte, die zufällig `111` lauten: der Scan meldete
         * einen „Restbestand" und rollte den Wechsel zurück.
         */
        const val SCAN_MIN_COLUMN_WIDTH = 10

        /** Breiteste Spalte, die der Scan noch als mögliche Nummern-Spalte ansieht. */
        const val SCAN_MAX_COLUMN_WIDTH = 32

        /**
         * Spaltenpakete je Runde — ein Statement je Paket, sonst wären es mehrere hundert
         * Round-Trips, während die Transaktion Sperren hält.
         */
        private const val SCAN_BATCH_SIZE = 60
    }
}
