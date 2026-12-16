package de.topicelite.admin_panel.gameschema

import org.jooq.DSLContext
import org.jooq.exception.DataAccessException

/** Up to [GameSchemaProbe.ROWS] rows of one entity as the mapping reads them, or why that failed. */
data class ProbeResult(
    val entity: GameEntity,
    val columns: List<GameField>,
    val rows: List<List<String?>>,
    val error: String? = null,
)

/**
 * The character key format of a server against its real rows: [format] and the layer that set it ([source], `null` =
 * framework default), a few [samples], how many of [total] keys fit, and the format the rows suggest.
 */
data class CharacterIdFit(
    val format: CharacterIdFormat,
    val source: String?,
    val samples: List<String>,
    val matching: Int,
    val total: Int,
    val suggestion: CharacterIdFormat.Suggestion?,
) {
    /** The rows suggest another format than the one set, and it fits more of them. */
    val suggestsOther: Boolean get() = suggestion != null && suggestion.format != format && suggestion.matching > matching
}

/**
 * The dry run of the database page: one read per entity with `LIMIT 5`, built from the mapping like every
 * repository query. Shows before anything is switched on whether names, JSON paths and types really fit.
 */
object GameSchemaProbe {
    const val ROWS = 5
    private const val MAX_CELL = 80

    /**
     * One cell as text; a JSON `null` under a JSON path (`charinfo.phone` of a character without a number) is empty
     * like a SQL `NULL`, not the word `null` ([GameSql.text] keeps it as text for search and comparison).
     */
    internal fun cell(field: ResolvedField, value: Any?): String? =
        value?.toString()?.takeUnless { field.json != null && it == "null" }

    fun run(schema: GameSchema, sql: DSLContext): List<ProbeResult> = GameEntities.all.mapNotNull { entity ->
        val table = schema.table(entity) ?: return@mapNotNull null
        val fields = entity.fields.mapNotNull(schema::resolve)
        if (fields.isEmpty()) return@mapNotNull null
        try {
            val records = sql.select(fields.map { GameSql.text(it).`as`(it.field.key) })
                .from(GameSql.table(table))
                .limit(ROWS)
                .fetch()
            ProbeResult(entity, fields.map { it.field }, records.map { r -> fields.indices.map { i -> cell(fields[i], r.get(i))?.let(::shorten) } })
        } catch (e: DataAccessException) {
            ProbeResult(entity, fields.map { it.field }, emptyList(), e.cause?.message ?: e.message)
        }
    }

    /**
     * Up to [limit] real character keys (`character.id`), the base of the format suggestion; `null` when the field is
     * not mapped or the read fails.
     */
    fun characterIdSamples(schema: GameSchema, sql: DSLContext, limit: Int = SAMPLE_KEYS): List<String>? {
        val id = schema.resolve(CharacterEntity.id) ?: return null
        return try {
            sql.selectDistinct(GameSql.text(id)).from(GameSql.table(id.table)).where(GameSql.text(id).isNotNull)
                .limit(limit).fetch().mapNotNull { it.value1() }
        } catch (_: DataAccessException) {
            null
        }
    }

    /** How the server's character keys fit its format: the suggestion from [samples] and how many fit the current one. */
    fun characterIdFit(schema: GameSchema, samples: List<String>): CharacterIdFit = CharacterIdFit(
        format = schema.characterIdFormat,
        source = schema.characterIdSource,
        samples = samples.take(SHOWN_KEYS),
        matching = samples.count(schema.characterIdFormat::matches),
        total = samples.size,
        suggestion = CharacterIdFormat.suggest(samples),
    )

    const val SAMPLE_KEYS = 50
    private const val SHOWN_KEYS = 3

    private fun shorten(value: String) =if (value.length > MAX_CELL) value.take(MAX_CELL) + "…" else value
}
