package de.topicelite.admin_panel.scriptmodules.economy

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The tests run on a copy of the schema of te_economy; where the resource is checked out as well, both must be equal. */
class EconomySchemaCopyTest {
    @Test
    fun `the copy equals the schema of the resource`() {
        val original = File("te_economy/sql/te_economy.sql")
        assumeTrue(original.isFile, "te_economy is not in this checkout")
        assertEquals(original.readText().replace("\r\n", "\n"), File(EconomyCatalogDbTest.SCHEMA).readText().replace("\r\n", "\n"))
    }
}
