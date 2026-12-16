package de.topicelite.admin_panel.gameschema

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlateRulesTest {

    private val default = PlateComparison.DEFAULT
    private val cased = PlateComparison(ignoreCase = false)
    private val trimmed = PlateComparison(trimEdges = true)

    @Test
    fun `the default is the comparison from before the setting`() {
        assertEquals("`plate` = ?", default.exactCondition("plate"))
        assertEquals(listOf<Any>("AB 1"), default.exactParams("AB 1"))
        assertEquals("`vehicle` LIKE ? AND CHAR_LENGTH(`vehicle`) > ? AND LOWER(`vehicle`) REGEXP ?", default.embedCondition("vehicle"))
        assertEquals(
            listOf<Any>("%King%", 4, """((plate|kennzeichen)[^a-z0-9]{0,6}|^\[ *)["']king["']"""),
            default.embedParams("King"),
        )
    }

    @Test
    fun `embedded match needs a plate key or the list start and quotes on both sides`() {
        val regex = Regex(default.embedParams("King")[2] as String)
        assertTrue(regex.containsMatchIn("""{"plate":"king","model":1}"""))
        assertTrue(regex.containsMatchIn("""["king",[[0,8]]]"""))
        assertFalse(regex.containsMatchIn("""{"lastname":"king"}"""))
        assertFalse(regex.containsMatchIn("""{"plate":"king2"}"""))
        assertFalse(regex.containsMatchIn("""[1,"king"]"""))
    }

    @Test
    fun `embedded spellings are found without case, only in the plate context`() {
        val props = """{"plate":"6E8M3SOM","label":"6e8m3som","tuning":["6e8M3som"],"plateIndex":1}"""
        assertEquals(setOf("6E8M3SOM"), default.embeddedSpellings(props, "6e8m3som"))
        assertEquals(setOf("ab 12"), default.embeddedSpellings("""["ab 12",[[0,8]]]""", "AB 12"))
        assertEquals(setOf("King", "KING"), default.embeddedSpellings("""{"plate":"King","kennzeichen":'KING'}""", "king"))
        assertTrue(default.embeddedSpellings("""{"plate":"KING2"}""", "king").isEmpty())
    }

    @Test
    fun `with case only the exact spelling counts, the key still without case`() {
        assertEquals(setOf("King"), cased.embeddedSpellings("""{"Plate":"King","kennzeichen":"KING"}""", "King"))
        assertEquals("`plate` = ? AND CAST(`plate` AS BINARY) = CAST(? AS BINARY)", cased.exactCondition("plate"))
        assertEquals(listOf<Any>("AB", "AB"), cased.exactParams("AB"))
        val sql = cased.embedParams("Ab1")[2] as String
        assertTrue(sql.startsWith("(?-i)"))
        assertTrue(sql.contains("Ab1"), "the spelling stays as it is")
        assertFalse(cased.embedCondition("v").contains("LOWER"))
        assertFalse(cased.same("ab 1", "AB 1"))
        assertTrue(default.same("ab 1", "AB 1 "))
    }

    @Test
    fun `without the edges the plate is trimmed and spaces inside the quotes are allowed`() {
        assertEquals("TRIM(`plate`) = ?", trimmed.exactCondition("plate"))
        assertEquals(listOf<Any>("AB 1"), trimmed.exactParams(" AB 1 "))
        assertEquals(setOf("AB 1"), trimmed.embeddedSpellings("""{"plate":" AB 1  "}""", "AB 1 "))
        assertTrue(default.embeddedSpellings("""{"plate":" AB 1  "}""", "AB 1").isEmpty())
        assertTrue(Regex(trimmed.embedParams("AB 1")[2] as String).containsMatchIn("""{"plate":"ab 1  "}"""))
    }

    @Test
    fun `characters of a regex in a plate from the database stay literal`() {
        val regex = Regex(default.embedParams("A.B")[2] as String)
        assertTrue(regex.containsMatchIn("""{"plate":"a.b"}"""))
        assertFalse(regex.containsMatchIn("""{"plate":"axb"}"""))
    }

    @Test
    fun `format checks pattern and length`() {
        assertEquals(PlateFormat("@@@ ###", 8), PlateFormat.DEFAULT)
        assertEquals("LS ####", PlateFormat.of("ls ####", 7).pattern)
        assertFailsWith<SchemaInputException> { PlateFormat.of("@@@ ###", 9) }
        assertFailsWith<SchemaInputException> { PlateFormat.of("@@@@ ####", 8) }
        assertFailsWith<SchemaInputException> { PlateFormat.of("@@-###", 8) }
        assertFailsWith<SchemaInputException> { PlateFormat.of("ABC 123", 8) }
        assertFailsWith<SchemaInputException> { PlateFormat.of(" @@###", 8) }
        assertFailsWith<SchemaInputException> { PlateFormat.of("@@@@", 3) }
        assertNull(PlateFormat.orNull("@@@ ###", null))
        assertNull(PlateFormat.orNull("bad!", 8))
    }

    @Test
    fun `forced places always move, kept ones stay`() {
        val rules = PlateRules(keptColumns = setOf("evidence_records.target_ref", "owned_vehicles.plate"))
        val forced = setOf("owned_vehicles.plate")
        assertTrue(rules.rewrites("owned_vehicles.plate", forced))
        assertFalse(rules.rewrites("evidence_records.target_ref", forced))
        assertTrue(rules.rewrites("vehicle_tuning.plate", forced))
        assertTrue(PlateRules.DEFAULT.rewrites("evidence_records.target_ref", emptySet()))
        assertFalse(PlateRules.DEFAULT.rewrites("rentals.plate", emptySet(), setOf("rentals.plate")), "role foreign stays")
    }
}
