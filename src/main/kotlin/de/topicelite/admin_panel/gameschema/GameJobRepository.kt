package de.topicelite.admin_panel.gameschema

import org.springframework.stereotype.Component

/** A job with its label; the label falls back to the name where the table has none. */
data class GameJob(val name: String, val label: String)

/** A rank of a job. */
data class GameJobGrade(val grade: Int, val label: String)

/**
 * Jobs and ranks of the main server's game database through the mapping (entities `job` and `jobGrade`). QBCore
 * and Qbox keep their jobs in Lua (`shared/jobs.lua`), so there both are not mapped and the lists stay empty.
 */
@Component
class GameJobRepository(private val sessions: GameSessions) {
    /** All jobs, sorted by label. */
    fun all(): List<GameJob>? = sessions.onPrimary("Jobs laden") { JobQueries.all(it) }

    /** Ranks of [job], sorted by rank. */
    fun grades(job: String): List<GameJobGrade>? = sessions.onPrimary("Ränge laden") { JobQueries.grades(it, job) }
}

/** The queries behind [GameJobRepository], on any [GameSession]. */
object JobQueries {
    private const val J = "j"
    private const val G = "g"

    fun all(s: GameSession): List<GameJob>? {
        val table = s.schema.table(JobEntity) ?: return null
        val name = s.schema.field(JobEntity.name, J) ?: return null
        val label = s.schema.field(JobEntity.label, J)
        val fields = listOfNotNull(name.`as`("name"), label?.`as`("label"))
        return s.sql.select(fields).from(GameSql.table(table, J)).orderBy(label ?: name).fetch()
            .mapNotNull { r -> r.textOf("name")?.let { GameJob(it, r.textOf("label") ?: it) } }
    }

    fun grades(s: GameSession, job: String): List<GameJobGrade>? {
        val table = s.schema.table(JobGradeEntity) ?: return null
        val jobField = s.schema.field(JobGradeEntity.job, G) ?: return null
        val grade = s.schema.field(JobGradeEntity.grade, G) ?: return null
        val label = s.schema.field(JobGradeEntity.label, G)
        val fields = listOfNotNull(grade.`as`("grade"), label?.`as`("label"))
        return s.sql.select(fields).from(GameSql.table(table, G)).where(jobField.eq(job)).fetch()
            .mapNotNull { r -> r.intOf("grade")?.let { GameJobGrade(it, r.textOf("label").orEmpty()) } }
            .sortedBy { it.grade }
    }
}
