package de.topicelite.admin_panel.gameschema

import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Component

/**
 * One employment as the multijob script keeps it (entity `employment`). The optional fields are `null` where the
 * mapping does not have them; [hiredAt] and [lastSeen] are the database's text of the point in time (its wall clock).
 */
data class GameEmployment(
    val characterId: String,
    val job: String,
    val grade: Int,
    val suspended: Boolean = false,
    val dutySeconds: Long? = null,
    val dutyCount: Int? = null,
    val hiredAt: String? = null,
    val lastSeen: String? = null,
)

/** Employments of the main server's game database through the mapping (entity `employment`). */
@Component
class GameEmploymentRepository(private val sessions: GameSessions) {
    /** The employments of [id]; `null` when the entity is not mapped or the database fails. */
    fun ofCharacter(id: CharacterId): List<GameEmployment>? =
        sessions.onPrimary("Anstellungen laden") { EmploymentQueries.ofCharacters(it, listOf(id.value)) }
}

/** The queries behind [GameEmploymentRepository] and the faction lists, on any [GameSession]. */
object EmploymentQueries {
    private const val E = "e"
    private const val C = "c"
    private const val CHUNK = 500

    /** The server keeps employments: the entity has a table and its required fields are mapped. */
    fun mapped(schema: GameSchema): Boolean =
        schema.table(EmploymentEntity) != null &&
            schema.hasAll(EmploymentEntity.character, EmploymentEntity.job, EmploymentEntity.grade)

    /** Employments of these characters, `null` when not [mapped]. */
    fun ofCharacters(s: GameSession, ids: Collection<String>): List<GameEmployment>? {
        if (!mapped(s.schema)) return null
        if (ids.isEmpty()) return emptyList()
        val character = s.schema.field(EmploymentEntity.character, E)!!
        return ids.distinct().chunked(CHUNK).flatMap { chunk -> read(s, character.`in`(chunk)) ?: return null }
    }

    /**
     * Employments in these jobs whose character still exists (rows of deleted characters stay out, like the
     * faction lists always had it); `null` when not [mapped] or the character table is not.
     */
    fun ofJobs(s: GameSession, jobs: Collection<String>): List<GameEmployment>? {
        if (!mapped(s.schema)) return null
        if (jobs.isEmpty()) return emptyList()
        val characterTable = s.schema.table(CharacterEntity) ?: return null
        val id = s.schema.field(CharacterEntity.id, C) ?: return null
        val job = s.schema.field(EmploymentEntity.job, E)!!
        val character = s.schema.field(EmploymentEntity.character, E)!!
        val existing = character.`in`(s.sql.select(id).from(GameSql.table(characterTable, C)))
        return read(s, job.`in`(jobs.distinct()).and(existing))
    }

    /**
     * Only rows of kind `job` where the table also holds other groups (Qbox `player_groups`: jobs and gangs,
     * field `kind`); without the field every row.
     */
    internal fun onlyJobs(schema: GameSchema): Condition {
        val kind = schema.resolve(EmploymentEntity.kind) ?: return DSL.trueCondition()
        val stored = kind.valueMap.storedOf(EmploymentEntity.JOB)
        if (stored.isEmpty()) return DSL.falseCondition()
        return GameSql.text(kind, E).`in`(stored)
    }

    private fun read(s: GameSession, condition: Condition): List<GameEmployment>? {
        val schema = s.schema
        val table = schema.table(EmploymentEntity) ?: return null
        val suspended = schema.resolve(EmploymentEntity.suspended)
        val selected: List<Field<String>> = listOfNotNull(
            schema.field(EmploymentEntity.character, E)?.`as`("character"),
            schema.field(EmploymentEntity.job, E)?.`as`("job"),
            schema.field(EmploymentEntity.grade, E)?.`as`("grade"),
            suspended?.let { GameSql.text(it, E).`as`("suspended") },
            schema.field(EmploymentEntity.dutySeconds, E)?.`as`("dutySeconds"),
            schema.field(EmploymentEntity.dutyCount, E)?.`as`("dutyCount"),
            schema.field(EmploymentEntity.hiredAt, E)?.`as`("hiredAt"),
            schema.field(EmploymentEntity.lastSeen, E)?.`as`("lastSeen"),
        )
        val values = suspended?.valueMap
        return s.sql.select(selected).from(GameSql.table(table, E)).where(condition, onlyJobs(schema)).fetch().mapNotNull { r ->
            GameEmployment(
                characterId = r.textOf("character") ?: return@mapNotNull null,
                job = r.textOf("job")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                // scripts keep the grade as text as well; a value that is no number reads as grade 0
                grade = r.intOf("grade") ?: 0,
                suspended = values?.logicalOf(r.textOf("suspended")) == EmploymentEntity.SUSPENDED,
                dutySeconds = r.longOf("dutySeconds"),
                dutyCount = r.intOf("dutyCount"),
                hiredAt = r.textOf("hiredAt"),
                lastSeen = r.textOf("lastSeen"),
            )
        }
    }
}
