package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Immigration through the mapping against the ESX mini schema: a status column next to the character. */
@Testcontainers(disabledWithoutDocker = true)
class GameImmigrationRepositoryDbTest {
    private val profiles = SchemaProfiles()

    /** Like an immigration script that keeps `users.immigrated` (1 = let in); the private profiles are not exported. */
    private val statusColumn = SchemaYaml.read(
        """
        key: srv
        kind: override
        entities:
          immigration:
            table: users
            fields:
              character: identifier
              status: { column: immigrated, values: { admitted: [1], waiting: [0] } }
        """.trimIndent(),
        LayerKind.OVERRIDE,
    )

    private fun session(vararg layers: SchemaLayer) =
        GameSession(GameSql.context(GameTestDatabases.dataSource("esx"), SQLDialect.MARIADB), GameSchema(listOf(profiles.framework("esx")!!) + layers))

    @Test
    fun `waiting characters come from the translated status, sorted by last and first name`() {
        val waiting = ImmigrationQueries.waiting(session(statusColumn), 10)!!
        assertEquals(listOf("char2:aaaa1111", "char1:bbbb2222"), waiting.map { it.characterId })
        assertEquals("Bert", waiting.first().firstName)
    }

    @Test
    fun `the status of several characters, unknown keys are missing, optional fields stay empty`() {
        val states = ImmigrationQueries.ofCharacters(session(statusColumn), listOf("char1:aaaa1111", "char2:aaaa1111", "char9:none"))!!
        assertEquals(setOf("char1:aaaa1111", "char2:aaaa1111"), states.keys)
        assertTrue(states.getValue("char1:aaaa1111").admitted)
        assertEquals(ImmigrationEntity.WAITING, states.getValue("char2:aaaa1111").status)
        assertEquals("0", states.getValue("char2:aaaa1111").storedStatus)
        assertNull(states.getValue("char1:aaaa1111").officer)
    }

    @Test
    fun `without a mapping there is no answer, and a translation without waiting values finds nobody`() {
        assertNull(ImmigrationQueries.waiting(session(), 10))
        assertNull(ImmigrationQueries.ofCharacters(session(), listOf("char1:aaaa1111")))
        val onlyAdmitted = statusColumn.copy(
            entities = mapOf(
                "immigration" to EntityMapping(
                    SqlIdentifier.of("users"),
                    mapOf(
                        "character" to FieldMapping.Column(SqlIdentifier.of("identifier")),
                        "status" to FieldMapping.Column(
                            SqlIdentifier.of("immigrated"),
                            values = ValueMap.of(ImmigrationEntity.status, mapOf(ImmigrationEntity.ADMITTED to listOf("1"))),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(emptyList(), ImmigrationQueries.waiting(session(onlyAdmitted), 10))
        assertEquals("1", ImmigrationQueries.ofCharacters(session(onlyAdmitted), listOf("char1:aaaa1111"))!!.getValue("char1:aaaa1111").storedStatus)
    }
}
