package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.PlateComparison
import de.topicelite.admin_panel.models.fiveMDatabase.PlateOccurrence
import de.topicelite.admin_panel.services.fivem.PlateScanner.PlateColumn
import de.topicelite.admin_panel.services.fivem.PlateScanner.ScanBranch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlateScannerTest {

    private val column = PlateColumn("owned_vehicles", "plate")
    private val props = PlateColumn("owned_vehicles", "vehicle")
    private val default = PlateComparison.DEFAULT

    @Test
    fun `exact scan counts each plate and filters with IN`() {
        val (sql, params) = PlateScanner.scanQuery(ScanBranch.EXACT, listOf(column), listOf("OLD", "NEW"), default)
        assertEquals(
            "SELECT t, c, p0, p1 FROM (SELECT 'owned_vehicles' AS t, 'plate' AS c, SUM(`plate` = ?) AS p0, " +
                "SUM(`plate` = ?) AS p1 FROM `owned_vehicles` WHERE `plate` IN (?, ?)) scan WHERE p0 > 0 OR p1 > 0",
            sql,
        )
        assertEquals(listOf("OLD", "NEW", "OLD", "NEW"), params)
    }

    @Test
    fun `with another comparison the exact scan filters with the same condition as it counts`() {
        val rule = PlateComparison(ignoreCase = false, trimEdges = true)
        val (sql, params) = PlateScanner.scanQuery(ScanBranch.EXACT, listOf(column), listOf("AB1 "), rule)
        val condition = rule.exactCondition("plate")
        assertTrue(sql.contains("SUM($condition) AS p0"))
        assertTrue(sql.contains("WHERE ($condition)) scan"))
        assertEquals(listOf("AB1", "AB1", "AB1", "AB1"), params, "trimmed, twice for the binary comparison")
    }

    @Test
    fun `embedded scan passes three parameters per plate, then the LIKE filters`() {
        val (sql, params) = PlateScanner.scanQuery(ScanBranch.EMBEDDED, listOf(props), listOf("AB1"), default)
        assertTrue(sql.contains("SUM(${default.embedCondition("vehicle")}) AS p0"))
        assertTrue(sql.endsWith("WHERE `vehicle` LIKE ?) scan WHERE p0 > 0"))
        assertEquals(default.embedParams("AB1") + "%AB1%", params)
    }

    @Test
    fun `parameters repeat for every column of a batch`() {
        val (_, params) = PlateScanner.scanQuery(ScanBranch.EXACT, listOf(column, column), listOf("A"), default)
        assertEquals(listOf("A", "A", "A", "A"), params)
    }

    @Test
    fun `scope is the same for backup, rewrite and verification`() {
        val exact = PlateScanner.scope(PlateOccurrence("impound_records", "plate", 1, embedded = false), "AB1", default)
        assertEquals("`plate` = ?", exact.whereSql)
        assertEquals(listOf<Any>("AB1"), exact.params)
        val embedded = PlateScanner.scope(PlateOccurrence("owned_vehicles", "vehicle", 1, embedded = true), "AB1", default)
        assertEquals(default.embedCondition("vehicle"), embedded.whereSql)
        assertEquals(default.embedParams("AB1"), embedded.params)
    }

    @Test
    fun `replace covers every spelling in one nested expression`() {
        val (sql, params) = PlateScanner.replaceAll("vehicle", listOf("6E8M3SOM", "6e8m3som"), "NEW 1")
        assertEquals("REPLACE(REPLACE(`vehicle`, ?, ?), ?, ?)", sql)
        assertEquals(listOf<Any>("6E8M3SOM", "NEW 1", "6e8m3som", "NEW 1"), params)
    }

    @Test
    fun `quick conflict query has the parameters of the comparison per column`() {
        val sql = PlateScanner.quickConflictQuery(listOf(column, PlateColumn("bl_tuner", "plate")), default)
        assertEquals(2, sql.count { it == '?' })
        assertTrue(sql.startsWith("SELECT t FROM (SELECT 'owned_vehicles' AS t, COUNT(*) AS n"))
        val cased = PlateScanner.quickConflictQuery(listOf(column), PlateComparison(ignoreCase = false))
        assertEquals(2, cased.count { it == '?' })
    }
}
