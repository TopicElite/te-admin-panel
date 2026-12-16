package de.topicelite.admin_panel.gameschema

import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Component

/**
 * The immigration of one character as the server's immigration script keeps it. [status] is the logical value
 * (`waiting`, `admitted`, `denied`), `null` when the stored value [storedStatus] is not in the translation. The
 * optional fields are `null` when the mapping does not have them.
 */
data class GameImmigration(
    val characterId: String,
    val status: String?,
    val storedStatus: String?,
    val officer: String? = null,
    val decidedAt: String? = null,
    val note: String? = null,
) {
    val admitted: Boolean get() = status == ImmigrationEntity.ADMITTED
}

/** A character waiting for immigration, read from the database (no live list from te_bridge). */
data class GameWaitingCharacter(val characterId: String, val firstName: String, val lastName: String)

/** Immigration state of the main server's game database through the mapping (entity `immigration`). */
@Component
class GameImmigrationRepository(private val sessions: GameSessions) {
    /** Characters whose status reads `waiting`; `null` when the entity is not mapped or the database fails. */
    fun waitingCharacters(limit: Int = 500): List<GameWaitingCharacter>? =
        sessions.onPrimary("Wartende Einreisen") { ImmigrationQueries.waiting(it, limit) }

    /** Immigration of these characters by key; characters without a row are missing from the map. */
    fun ofCharacters(ids: Collection<String>): Map<String, GameImmigration>? =
        if (ids.isEmpty()) emptyMap() else sessions.onPrimary("Einreise-Status") { ImmigrationQueries.ofCharacters(it, ids) }
}

/** The queries behind [GameImmigrationRepository], on any [GameSession]. */
object ImmigrationQueries {
    private const val I = "i"
    private const val C = "c"
    private const val CHUNK = 500

    /**
     * Stored values are compared like [ValueMap.logicalOf]: trimmed and case-insensitive. A number column is
     * compared as text, so a number column holding 0 matches the stored value `0`.
     */
    private fun statusIn(status: Field<String>, stored: List<String>): Condition =
        DSL.lower(DSL.trim(status)).`in`(stored.map { it.trim().lowercase() })

    fun waiting(s: GameSession, limit: Int): List<GameWaitingCharacter>? {
        val table = s.schema.table(ImmigrationEntity) ?: return null
        val character = s.schema.field(ImmigrationEntity.character, I) ?: return null
        val statusField = s.schema.resolve(ImmigrationEntity.status) ?: return null
        val stored = statusField.valueMap.storedOf(ImmigrationEntity.WAITING)
        if (stored.isEmpty()) return emptyList()
        val characterTable = s.schema.table(CharacterEntity) ?: return null
        val id = s.schema.resolve(CharacterEntity.id) ?: return null
        val characterKey = s.schema.resolve(ImmigrationEntity.character) ?: return null
        val firstName = s.schema.field(CharacterEntity.firstName, C) ?: return null
        val lastName = s.schema.field(CharacterEntity.lastName, C) ?: return null
        return s.sql.select(character.`as`("id"), firstName.`as`("firstName"), lastName.`as`("lastName"))
            .from(GameSql.table(table, I))
            .join(GameSql.table(characterTable, C))
            .on(GameSql.same(s.schema, id, C, characterKey, I))
            .where(statusIn(GameSql.text(statusField, I), stored))
            // without a first name the character is still being created and cannot be let in yet
            .and(firstName.isNotNull).and(firstName.ne(""))
            .orderBy(lastName, firstName).limit(limit).fetch()
            .mapNotNull { r ->
                GameWaitingCharacter(r.textOf("id") ?: return@mapNotNull null, r.textOf("firstName").orEmpty(), r.textOf("lastName").orEmpty())
            }
    }

    fun ofCharacters(s: GameSession, ids: Collection<String>): Map<String, GameImmigration>? {
        val table = s.schema.table(ImmigrationEntity) ?: return null
        val character = s.schema.field(ImmigrationEntity.character, I) ?: return null
        val statusField = s.schema.resolve(ImmigrationEntity.status) ?: return null
        val values = statusField.valueMap
        val selected = listOfNotNull(
            character.`as`("id"),
            GameSql.text(statusField, I).`as`("status"),
            s.schema.field(ImmigrationEntity.officer, I)?.`as`("officer"),
            s.schema.field(ImmigrationEntity.decidedAt, I)?.`as`("decidedAt"),
            s.schema.field(ImmigrationEntity.note, I)?.`as`("note"),
        )
        return ids.distinct().chunked(CHUNK).flatMap { chunk ->
            s.sql.select(selected).from(GameSql.table(table, I)).where(character.`in`(chunk)).fetch().mapNotNull { r ->
                val id = r.textOf("id") ?: return@mapNotNull null
                val stored = r.textOf("status")
                GameImmigration(id, values.logicalOf(stored), stored, r.textOf("officer"), r.textOf("decidedAt"), r.textOf("note"))
            }
        }.associateBy { it.characterId }
    }
}
