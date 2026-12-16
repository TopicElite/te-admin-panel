package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.GameSchema
import de.topicelite.admin_panel.gameschema.PlateComparison
import de.topicelite.admin_panel.gameschema.ReferenceEntry
import de.topicelite.admin_panel.gameschema.ReferenceKind
import de.topicelite.admin_panel.gameschema.ReferenceMatch
import de.topicelite.admin_panel.gameschema.ReferenceRole
import de.topicelite.admin_panel.gameschema.SnapshotTables
import de.topicelite.admin_panel.gameschema.VehicleEntity
import de.topicelite.admin_panel.gameserver.GameDatabase
import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import de.topicelite.admin_panel.models.fiveMDatabase.PlateScanResult
import java.sql.Connection
import java.sql.ResultSet

/**
 * Runtime scan of a game database for plates, for [FiveMVehiclePlateService], [FiveMVehicleDeleteService] and the
 * list of places in the plate settings ([PlateLocations]). No foreign key points at `owned_vehicles.plate`, so
 * there is no maintained table list: the scan searches the columns the schema has right now, plus the `PLATE`
 * references of the schema mapping ([references]). It compares by the rule of the server ([comparison]).
 *
 * ⚠️ Two filters, both narrow on purpose: *where* it searches (columns with `plate` in the name, text columns only
 * in plate tables, no snapshots) and *what* a hit looks like ([PlateComparison.embedCondition]). Every loosening
 * produced false alarms, and for the old plate `REPLACE()` would have written there.
 */
internal class PlateScanner(
    private val database: () -> GameDatabase?,
    private val references: () -> List<ReferenceEntry>,
    private val comparison: PlateComparison,
) {

    /**
     * Tabellen, in denen [plate] in einer Spalte mit `plate` im Namen steht — schnell genug für jeden
     * Tastendruck. `null` = Datenbank nicht erreichbar, bewusst nicht `emptyList()`: sonst sähe ein
     * DB-Ausfall wie „Kennzeichen ist frei" aus.
     */
    fun quickConflicts(plate: String): List<String>? {
        val columns = plateNamedColumns() ?: return null
        val hits = sortedSetOf<String>()
        for (batch in columns.chunked(SCAN_BATCH_SIZE)) {
            val params = batch.flatMap { comparison.exactParams(plate) }
            val found = query(quickConflictQuery(batch, comparison), params) { rs ->
                buildList<String> { while (rs.next()) rs.getString("t")?.let { add(it) } }
            } ?: return null
            hits.addAll(found)
        }
        return hits.toList()
    }

    /**
     * Fundstellen je Kennzeichen in der ganzen Game-DB, ein Durchlauf für alle [plates] (der Scan ist
     * der teure Teil). `null` = DB nicht erreichbar.
     */
    fun scan(plates: List<String>): Map<String, PlateScanResult>? {
        if (plates.isEmpty()) return emptyMap()
        // Das kürzeste Kennzeichen entscheidet: eine Spalte, die auch nur eines fassen kann, gehört dazu.
        val exactColumns = plateNamedColumns(minLength = plates.minOf { it.trim().length.coerceAtLeast(1) }) ?: return null
        val embedColumns = textColumns(minLength = MIN_EMBED_LENGTH) ?: return null

        val found = plates.associateWith { mutableListOf<PlateOccurrence>() }
        val hits = (scanBranch(ScanBranch.EXACT, exactColumns, plates) ?: return null) +
            (scanBranch(ScanBranch.EMBEDDED, embedColumns, plates) ?: return null)
        hits.forEach { (plate, occurrence) -> found[plate]?.add(occurrence) }

        val scanned = exactColumns.size + embedColumns.size
        return plates.associateWith { plate ->
            PlateScanResult(
                plate = plate,
                occurrences = found[plate].orEmpty().sortedWith(compareBy({ it.embedded }, { it.table }, { it.column })),
                scannedColumns = scanned,
                reachable = true,
            )
        }
    }

    /**
     * Spalten aus [occurrences], in denen [plate] auf der Transaktions-Connection noch steht —
     * mit derselben Bedingung wie Scan und `UPDATE` ([scope]), sonst meldete eine Chatnachricht mit
     * dem Kennzeichen als Wort einen Rest und rollte zurück.
     */
    fun remainingIn(conn: Connection, occurrences: List<PlateOccurrence>, plate: String): Set<String> {
        val hits = mutableSetOf<String>()
        for (batch in occurrences.chunked(SCAN_BATCH_SIZE)) {
            val scopes = batch.map { it to scope(it, plate, comparison) }
            val union = scopes.joinToString(" UNION ALL ") { (occ, scope) ->
                "SELECT '${occ.label}' AS col, COUNT(*) AS n FROM `${occ.table}` WHERE ${scope.whereSql}"
            }
            val params = scopes.flatMap { (_, scope) -> scope.params }
            conn.select("SELECT col FROM ($union) scan WHERE n > 0", *params.toTypedArray()) { rs ->
                while (rs.next()) rs.getString("col")?.let { hits.add(it) }
            }
        }
        return hits
    }

    /**
     * Every spelling of [plate] in the plate context of [occurrence] (embedded only), read on the transaction
     * connection with the same [scope] as the rewrite. `REPLACE()` compares case-sensitively while the scan may not:
     * GTA writes `"plate":"AB12CD"` into the props JSON while the plate column may hold `ab12cd`.
     */
    fun embeddedSpellingsIn(conn: Connection, occurrence: PlateOccurrence, plate: String): Set<String> {
        val scope = scope(occurrence, plate, comparison)
        return conn.select(
            "SELECT `${occurrence.column}` FROM `${occurrence.table}` WHERE ${scope.whereSql}",
            *scope.params.toTypedArray(),
        ) { rs -> buildSet { while (rs.next()) rs.getString(1)?.let { addAll(comparison.embeddedSpellings(it, plate)) } } }
    }

    /** Backup, rewrite and verification scope of a place under the rule of this scanner. */
    fun scope(occurrence: PlateOccurrence, plate: String): SqlScope = scope(occurrence, plate, comparison)

    private fun <T> query(sql: String, params: List<Any?>, block: (ResultSet) -> T): T? =
        database()?.query(sql, *params.toTypedArray(), block = block)

    private fun scanBranch(
        branch: ScanBranch,
        columns: List<PlateColumn>,
        plates: List<String>,
    ): List<Pair<String, PlateOccurrence>>? {
        val hits = mutableListOf<Pair<String, PlateOccurrence>>()
        for (batch in columns.chunked(SCAN_BATCH_SIZE)) {
            val (sql, params) = scanQuery(branch, batch, plates, comparison)
            hits += query(sql, params) { rs -> readScanRows(rs, plates, branch.embedded) } ?: return null
        }
        return hits
    }

    private fun readScanRows(rs: ResultSet, plates: List<String>, embedded: Boolean): List<Pair<String, PlateOccurrence>> =
        buildList {
            while (rs.next()) {
                val table = rs.getString("t") ?: continue
                val column = rs.getString("c") ?: continue
                plates.forEachIndexed { i, plate ->
                    val n = rs.getInt("p$i")
                    if (!rs.wasNull() && n > 0) add(plate to PlateOccurrence(table, column, n, embedded))
                }
            }
        }

    /**
     * Spalten, deren **Name** ein Kennzeichen ankündigt — die Menge, in der ein Wert das Kennzeichen
     * *selbst* sein kann. Der Name ist das einzige belastbare Kriterium: eine `varchar(8)`-Spalte
     * allein sagt nichts. Dazu die exakten Verweise der Zuordnung, ohne die `ignored`.
     *
     * @param minLength zu kurze Spalten können das Kennzeichen nicht enthalten
     */
    private fun plateNamedColumns(minLength: Int = 1): List<PlateColumn>? = query(
        """
        SELECT TABLE_NAME, COLUMN_NAME
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND DATA_TYPE IN ('varchar', 'char')
          AND CHARACTER_MAXIMUM_LENGTH >= $minLength
          AND LOWER(TABLE_NAME) NOT REGEXP '${SnapshotTables.REGEX}'
          AND (${plateNameCondition("COLUMN_NAME")} OR CONCAT(TABLE_NAME, '.', COLUMN_NAME) IN (${labelList(used(ReferenceMatch.EXACT))}))
          AND CONCAT(TABLE_NAME, '.', COLUMN_NAME) NOT IN (${labelList(ignored())})
        ORDER BY TABLE_NAME, COLUMN_NAME
        """.trimIndent(),
        emptyList(),
    ) { rs -> readColumns(rs) }

    /**
     * Text-/JSON-Spalten, in denen ein Kennzeichen **in** einem größeren Wert stecken kann — nur in
     * Tabellen, die selbst eine `plate`-Spalte führen, plus die eingebetteten Verweise der Zuordnung.
     * Eine Resource, die Kennzeichen in einer Tabelle **ohne** `plate`-Spalte ablegt, gehört als
     * `embedded`-Verweis in die Zuordnung, sonst findet der Scan sie nicht.
     */
    private fun textColumns(minLength: Int): List<PlateColumn>? {
        val typeFilter = "(c.DATA_TYPE IN ('text','tinytext','mediumtext','longtext','json') " +
            "OR (c.DATA_TYPE IN ('varchar','char') AND c.CHARACTER_MAXIMUM_LENGTH >= $minLength))"
        return query(
            """
            SELECT c.TABLE_NAME, c.COLUMN_NAME
            FROM information_schema.columns c
            WHERE c.table_schema = DATABASE()
              AND $typeFilter
              AND LOWER(c.TABLE_NAME) NOT REGEXP '${SnapshotTables.REGEX}'
              AND EXISTS (
                SELECT 1 FROM information_schema.tables t
                WHERE t.TABLE_SCHEMA = c.TABLE_SCHEMA AND t.TABLE_NAME = c.TABLE_NAME
                  AND t.TABLE_TYPE = 'BASE TABLE'
              )
              AND (
                EXISTS (
                  SELECT 1 FROM information_schema.columns p
                  WHERE p.TABLE_SCHEMA = c.TABLE_SCHEMA AND p.TABLE_NAME = c.TABLE_NAME
                    AND p.DATA_TYPE IN ('varchar','char')
                    AND ${plateNameCondition("p.COLUMN_NAME")}
                )
                OR CONCAT(c.TABLE_NAME, '.', c.COLUMN_NAME) IN (${labelList(used(ReferenceMatch.EMBEDDED))})
              )
              AND CONCAT(c.TABLE_NAME, '.', c.COLUMN_NAME) NOT IN (${labelList(ignored())})
            ORDER BY c.TABLE_NAME, c.COLUMN_NAME
            """.trimIndent(),
            emptyList(),
        ) { rs -> readColumns(rs) }
    }

    private fun readColumns(rs: ResultSet): List<PlateColumn> =
        buildList { while (rs.next()) add(PlateColumn(rs.getString(1) ?: continue, rs.getString(2) ?: continue)) }

    private fun used(match: ReferenceMatch): List<ReferenceEntry> =
        references().filter { it.match == match && it.role != ReferenceRole.IGNORED }

    private fun ignored(): List<ReferenceEntry> = references().filter { it.role == ReferenceRole.IGNORED }

    data class PlateColumn(val table: String, val column: String)

    /** Die zwei Zweige des Scans: Wert **ist** das Kennzeichen, oder es steckt **in** einem größeren Wert. */
    enum class ScanBranch(val embedded: Boolean) {
        /** [PlateComparison.exactCondition] on columns with `plate` in the name (uses existing indexes). */
        EXACT(false) {
            override fun hitCount(column: String, rule: PlateComparison) = "SUM(${rule.exactCondition(column)})"
            override fun hitParams(plate: String, rule: PlateComparison) = rule.exactParams(plate)
            override fun rowFilter(column: String, plates: List<String>, rule: PlateComparison) =
                if (rule == PlateComparison.DEFAULT) "`$column` IN (${plates.joinToString(", ") { "?" }})"
                else plates.joinToString(" OR ") { "(${rule.exactCondition(column)})" }
            override fun rowFilterParams(plates: List<String>, rule: PlateComparison): List<Any> =
                if (rule == PlateComparison.DEFAULT) plates else plates.flatMap(rule::exactParams)
        },

        /** [PlateComparison.embedCondition] on text columns; the exact hit falls out through `CHAR_LENGTH`. */
        EMBEDDED(true) {
            override fun hitCount(column: String, rule: PlateComparison) = "SUM(${rule.embedCondition(column)})"
            override fun hitParams(plate: String, rule: PlateComparison) = rule.embedParams(plate)
            override fun rowFilter(column: String, plates: List<String>, rule: PlateComparison) =
                plates.joinToString(" OR ") { "`$column` LIKE ?" }
            override fun rowFilterParams(plates: List<String>, rule: PlateComparison): List<Any> =
                plates.map { rule.embedParams(it).first() }
        };

        abstract fun hitCount(column: String, rule: PlateComparison): String
        abstract fun hitParams(plate: String, rule: PlateComparison): List<Any>
        abstract fun rowFilter(column: String, plates: List<String>, rule: PlateComparison): String
        abstract fun rowFilterParams(plates: List<String>, rule: PlateComparison): List<Any>
    }

    companion object {
        /** Spalten je SQL-Statement — sonst hunderte Round-Trips. */
        const val SCAN_BATCH_SIZE = 40

        /**
         * Nur Spalten ab dieser Länge können ein Kennzeichen **eingebettet** tragen; alles Kürzere
         * fasst nichts außer dem Kennzeichen selbst und wird bereits exakt geprüft.
         */
        const val MIN_EMBED_LENGTH = 20

        /**
         * Spaltenname kündigt ein Kennzeichen an. ⚠️ **`template` ausgenommen**, obwohl `plate` darin
         * steckt — beim Fahrzeug-Löschen hieße ein Treffer dort `DELETE … WHERE template = ?`.
         *
         * @param col qualifizierter Spaltenname im jeweiligen `information_schema`-Query
         */
        private fun plateNameCondition(col: String): String =
            "((LOWER($col) LIKE '%plate%' AND LOWER($col) NOT LIKE '%template%') OR LOWER($col) LIKE '%kennzeichen%')"

        /** `'table.column', …` für ein `IN (…)`; die Namen haben [de.topicelite.admin_panel.gameschema.SqlIdentifier] passiert. */
        private fun labelList(entries: List<ReferenceEntry>): String =
            entries.joinToString(", ") { "'${it.label}'" }.ifEmpty { "''" }

        /**
         * `REPLACE()` of every spelling in [spellings] by [newPlate], nested in one expression, with its
         * parameters in the order of the placeholders.
         */
        fun replaceAll(column: String, spellings: List<String>, newPlate: String): Pair<String, List<Any>> =
            spellings.fold("`$column`" to emptyList()) { (sql, params), spelling ->
                "REPLACE($sql, ?, ?)" to params + spelling + newPlate
            }

        /**
         * Backup-, Schreib- und Prüfumfang einer Fundstelle — **eine** Definition, sonst sicherte das
         * Backup etwas anderes, als geändert wird. Eingebettet mit derselben Kontext-Bedingung wie im Scan.
         */
        fun scope(occurrence: PlateOccurrence, plate: String, rule: PlateComparison): SqlScope =
            if (occurrence.embedded) SqlScope(occurrence.table, rule.embedCondition(occurrence.column), rule.embedParams(plate))
            else SqlScope(occurrence.table, rule.exactCondition(occurrence.column), rule.exactParams(plate))

        /** Ein Statement für einen Block Spalten: je Spalte und Kennzeichen die Zahl der Treffer (`p0`, `p1`, …). */
        fun scanQuery(branch: ScanBranch, batch: List<PlateColumn>, plates: List<String>, rule: PlateComparison): Pair<String, List<Any>> {
            val union = batch.joinToString(" UNION ALL ") { c ->
                val counts = plates.indices.joinToString(", ") { i -> "${branch.hitCount(c.column, rule)} AS p$i" }
                "SELECT '${c.table}' AS t, '${c.column}' AS c, $counts FROM `${c.table}` WHERE ${branch.rowFilter(c.column, plates, rule)}"
            }
            val params = batch.flatMap { plates.flatMap { branch.hitParams(it, rule) } + branch.rowFilterParams(plates, rule) }
            val counts = plates.indices.joinToString(", ") { "p$it" }
            val anyHit = plates.indices.joinToString(" OR ") { "p$it > 0" }
            return "SELECT t, c, $counts FROM ($union) scan WHERE $anyHit" to params
        }

        /** Tables of a batch that hold a plate as the whole value; the parameters per column from [PlateComparison.exactParams]. */
        fun quickConflictQuery(batch: List<PlateColumn>, rule: PlateComparison): String {
            val union = batch.joinToString(" UNION ALL ") { c ->
                "SELECT '${c.table}' AS t, COUNT(*) AS n FROM `${c.table}` WHERE ${rule.exactCondition(c.column)}"
            }
            return "SELECT t FROM ($union) scan WHERE n > 0"
        }

        /**
         * Places a plate change always takes along and a delete always deletes: the vehicle row (`vehicle.plate` of
         * the mapping) and every `PLATE` reference with role `record` (props JSON, parking row). One set for change,
         * delete and the list of places in the settings.
         */
        fun forcedLabels(schema: GameSchema): Set<String> =
            schema.references(ReferenceKind.PLATE).filter { it.role == ReferenceRole.RECORD }.map { it.label }.toSet() +
                listOfNotNull(schema.resolve(VehicleEntity.plate)?.takeIf { it.json == null }?.label)

        /** `PLATE` references with role `foreign`: a plate change leaves them alone (someone else's record). */
        fun foreignLabels(schema: GameSchema): Set<String> =
            schema.references(ReferenceKind.PLATE).filter { it.role == ReferenceRole.FOREIGN }.map { it.label }.toSet()
    }
}
