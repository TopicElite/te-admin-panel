package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Employments of a multijob script through the mapping (entity `employment`), with and without a mapping. */
@Testcontainers(disabledWithoutDocker = true)
class GameEmploymentRepositoryDbTest {
    private val profiles = SchemaProfiles()

    /** A script with other names, the grade as text and its own values for "suspended". */
    private val otherNames = SchemaYaml.read(
        """
        key: srv
        kind: override
        entities:
          employment:
            table: other_multijob
            fields:
              character: identifier
              job: jobName
              grade: jobGrade
              suspended: { column: blocked, values: { suspended: [blocked], employed: [free] } }
        """.trimIndent(),
        LayerKind.OVERRIDE,
    )

    private fun session(vararg layers: SchemaLayer) = GameSession(
        GameSql.context(GameTestDatabases.dataSource("multijob"), SQLDialect.MARIADB),
        GameSchema(listOf(profiles.framework("esx")!!) + layers),
    )

    private val example get() = profiles.script("multijob_table")!!

    @Test
    fun `the example profile reads all fields of a character`() {
        val jobs = EmploymentQueries.ofCharacters(session(example), listOf("char1:aaaa1111"))!!.associateBy { it.job }
        assertEquals(setOf("police", "mechanic"), jobs.keys)
        val police = jobs.getValue("police")
        assertEquals(2, police.grade)
        assertFalse(police.suspended)
        assertEquals(7200, police.dutySeconds)
        assertEquals(3, police.dutyCount)
        assertTrue(police.hiredAt!!.startsWith("2026-10-01 12:00:00"))
        assertTrue(jobs.getValue("mechanic").suspended)
    }

    @Test
    fun `employments in a job leave out characters that no longer exist`() {
        val police = EmploymentQueries.ofJobs(session(example), listOf("police"))!!
        assertEquals(setOf("char1:aaaa1111", "char2:aaaa1111"), police.map { it.characterId }.toSet())
    }

    @Test
    fun `other names, a text grade and an own translation of suspended`() {
        val s = session(otherNames)
        assertTrue(EmploymentQueries.mapped(s.schema))
        val rows = EmploymentQueries.ofCharacters(s, listOf("char2:aaaa1111", "char1:bbbb2222"))!!.associateBy { it.characterId }
        assertEquals(3, rows.getValue("char2:aaaa1111").grade)
        assertTrue(rows.getValue("char2:aaaa1111").suspended)
        assertEquals(0, rows.getValue("char1:bbbb2222").grade, "a grade that is no number reads as 0")
        assertFalse(rows.getValue("char1:bbbb2222").suspended)
        assertNull(rows.getValue("char2:aaaa1111").dutySeconds, "not mapped stays null")
    }

    @Test
    fun `without a mapping there is no answer and the feature is off`() {
        val s = session()
        assertFalse(EmploymentQueries.mapped(s.schema))
        assertNull(EmploymentQueries.ofCharacters(s, listOf("char1:aaaa1111")))
        assertNull(EmploymentQueries.ofJobs(s, listOf("police")))
        assertEquals(GameFeature.MULTIJOB, GameFeatures.gapIn(s.schema, GameFeature.MULTIJOB, "live")!!.feature)
        assertNull(GameFeatures.gapIn(session(example).schema, GameFeature.MULTIJOB, "live"))
    }

    @Test
    fun `characters with an active job, compared exactly, and their keys for counting`() {
        val s = session()
        assertEquals(setOf("char1:aaaa1111", "char1:bbbb2222"), CharacterQueries.withJobs(s, listOf("police"))!!.map { it.id.value }.toSet())
        assertEquals(emptyList(), CharacterQueries.withJobs(s, listOf("pol")))
        assertEquals(
            setOf("char1:aaaa1111" to "police", "char1:bbbb2222" to "police", "char2:aaaa1111" to "mechanic"),
            CharacterQueries.keysWithJobs(s, listOf("police", "mechanic"))!!.toSet(),
        )
    }
}
