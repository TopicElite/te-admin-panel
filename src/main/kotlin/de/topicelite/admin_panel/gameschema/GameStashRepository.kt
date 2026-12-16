package de.topicelite.admin_panel.gameschema

import org.jooq.Condition
import org.jooq.Field
import org.jooq.Record
import org.jooq.SelectJoinStep
import org.jooq.impl.DSL
import org.springframework.stereotype.Component

/**
 * One stash (ox_inventory: one row per `owner` + `name`). [owner] is `""` for a shared stash (`''` or `NULL` in the
 * table), the character key for a personal one. [data] is only read where asked for, a row can be 35 kB.
 */
data class GameStash(
    val name: String,
    val owner: String,
    val ownerFirstName: String?,
    val ownerLastName: String?,
    /** Number of entries in the stored JSON; `null` for an empty or never saved stash. */
    val itemCount: Int?,
    /** As written (text), no time-zone shift. */
    val lastUpdated: String?,
    val data: String? = null,
) {
    val ownerName: String? get() = if (ownerFirstName != null && ownerLastName != null) "$ownerFirstName $ownerLastName" else null
}

/** Which stashes to show: only those of a character, only shared ones, or all. */
enum class StashLink { CHARACTER, SHARED }

/** Search terms of the stash list; [item] is an exact item name inside the stored JSON. */
data class StashFilter(
    val name: String? = null,
    val ownerName: String? = null,
    val item: String? = null,
    val link: StashLink? = null,
)

/** How many rows a stash name has: the shared one (owner empty) and personal ones. */
data class StashPresenceRow(val name: String, val sharedRow: Boolean, val ownerRows: Int)

/**
 * Stashes of the main server's game database through the schema mapping (entity `stash`, `docs/game-database.md`).
 * Every method answers `null` when the database cannot be asked or the server has no stash table.
 */
@Component
class GameStashRepository(private val sessions: GameSessions) {
    fun search(filter: StashFilter, limit: Int, offset: Int): List<GameStash>? =
        sessions.onPrimary("Lagersuche") { StashQueries.search(it, filter, limit, offset) }

    fun count(filter: StashFilter): Long? = sessions.onPrimary("Lagerzählung") { StashQueries.count(it, filter) }

    fun ownedBy(owner: String): List<GameStash>? = sessions.onPrimary("Lager eines Charakters") { StashQueries.ownedBy(it, owner) }

    fun find(name: String, owner: String): GameStash? = sessions.onPrimary("Lager laden") { StashQueries.find(it, name, owner) }

    fun presence(names: Collection<String>): List<StashPresenceRow>? =
        sessions.onPrimary("Lager je Name") { StashQueries.presence(it, names) }

    /** Content of the first stash of [owner] (the inventory fallback of a character). */
    fun dataOfOwner(owner: String): String? = sessions.onPrimary("Lager eines Besitzers") { StashQueries.dataOfOwner(it, owner) }

    fun updateDataOfOwner(owner: String, json: String): Int? =
        sessions.onPrimary("Lager eines Besitzers ändern") { StashQueries.updateDataOfOwner(it, owner, json) }

    /**
     * Writes [json] only when the stash still holds [expected]: a stash loaded and saved in between is not
     * overwritten (0 rows).
     */
    fun replaceData(name: String, owner: String, expected: String, json: String): Int? =
        sessions.onPrimary("Lager ändern") { StashQueries.replaceData(it, name, owner, expected, json) }

    /**
     * Contents of trunk and glovebox of [plates] where the inventory keeps them as stash rows named after the plate
     * (`vehicleStashes` of the mapping, qb-inventory): plate → part → stored JSON. Empty where the vehicle row has
     * the columns or the server names no such stash; `null` when the database cannot be asked.
     */
    fun ofVehicles(plates: Collection<String>): Map<String, Map<VehiclePart, String>>? =
        sessions.onPrimary("Fahrzeug-Lager") { StashQueries.ofVehicles(it, plates) }

    /** Stash name behind [part] of [plate] ([GameSchema.vehicleStashName]); `null` where the vehicle row holds it. */
    fun vehicleStashName(plate: String, part: VehiclePart): String? =
        sessions.onPrimary("Fahrzeug-Lager") { it.schema.vehicleStashName(part, plate) }
}

/** The queries behind [GameStashRepository], on any [GameSession]. */
object StashQueries {
    private const val S = "s"
    private const val OWNER = "o"
    private const val OWNER_FIRST = "ownerFirstName"
    private const val OWNER_LAST = "ownerLastName"
    private const val ITEM_COUNT = "itemCount"
    private const val OWNER_ALIAS = "owner"

    fun search(s: GameSession, filter: StashFilter, limit: Int, offset: Int): List<GameStash>? {
        val query = select(s, withData = false) ?: return null
        return query.where(conditions(s.schema, filter)).orderBy(s.schema.field(StashEntity.name, S)!!, ownerOf(s.schema))
            .limit(limit).offset(offset).fetch().map(::stash)
    }

    fun count(s: GameSession, filter: StashFilter): Long? {
        val table = s.schema.table(StashEntity) ?: return null
        if (!usable(s.schema)) return null
        var from: SelectJoinStep<Record> = s.sql.select(listOf<Field<*>>(DSL.count())).from(GameSql.table(table, S))
        if (canJoinOwner(s.schema)) from = joinOwner(s.schema, from)
        return from.where(conditions(s.schema, filter)).fetchOne(0, Long::class.javaObjectType)
    }

    fun ownedBy(s: GameSession, owner: String): List<GameStash>? {
        val ownerField = s.schema.field(StashEntity.owner, S) ?: return emptyList()
        val query = select(s, withData = false) ?: return null
        return query.where(ownerField.eq(owner)).orderBy(s.schema.field(StashEntity.name, S)!!).fetch().map(::stash)
    }

    fun find(s: GameSession, name: String, owner: String): GameStash? {
        val query = select(s, withData = true) ?: return null
        return query.where(s.schema.field(StashEntity.name, S)!!.eq(name), ownerOf(s.schema).eq(owner)).limit(1).fetchOne()?.let(::stash)
    }

    /** Compares names like the column does (without case), so the rows come back under their stored name. */
    fun presence(s: GameSession, names: Collection<String>): List<StashPresenceRow>? {
        val wanted = names.filter { it.isNotBlank() }.distinct()
        if (wanted.isEmpty()) return emptyList()
        val table = s.schema.table(StashEntity) ?: return null
        if (!usable(s.schema)) return null
        val name = s.schema.field(StashEntity.name, S)!!
        val owner = ownerOf(s.schema)
        val shared = DSL.max(DSL.`when`(owner.eq(""), 1).otherwise(0)).`as`("sharedRow")
        val personal = DSL.sum(DSL.`when`(owner.ne(""), 1).otherwise(0)).`as`("ownerRows")
        return s.sql.select(name.`as`("name"), shared, personal).from(GameSql.table(table, S))
            .where(name.`in`(wanted)).groupBy(name).fetch()
            .map { StashPresenceRow(it.textOf("name")!!, (it.intOf("sharedRow") ?: 0) > 0, it.intOf("ownerRows") ?: 0) }
    }

    fun dataOfOwner(s: GameSession, owner: String): String? {
        val table = s.schema.table(StashEntity) ?: return null
        val ownerField = s.schema.field(StashEntity.owner, S) ?: return null
        val data = s.schema.field(StashEntity.data, S) ?: return null
        return s.sql.select(data).from(GameSql.table(table, S)).where(ownerField.eq(owner)).limit(1).fetchOne()?.value1()
    }

    fun updateDataOfOwner(s: GameSession, owner: String, json: String): Int? {
        val table = s.schema.table(StashEntity) ?: return null
        val ownerColumn = s.schema.resolve(StashEntity.owner)?.takeIf { it.json == null } ?: return null
        val data = s.schema.resolve(StashEntity.data)?.takeIf { it.json == null } ?: return null
        return s.sql.update(GameSql.table(table)).set(GameSql.column(data), json).where(GameSql.column(ownerColumn).eq(owner)).execute()
    }

    fun replaceData(s: GameSession, name: String, owner: String, expected: String, json: String): Int? {
        val table = s.schema.table(StashEntity) ?: return null
        val nameColumn = s.schema.resolve(StashEntity.name)?.takeIf { it.json == null } ?: return null
        val data = s.schema.resolve(StashEntity.data)?.takeIf { it.json == null } ?: return null
        val ownerColumn = s.schema.resolve(StashEntity.owner)?.takeIf { it.json == null }
        val ownerCondition = ownerColumn?.let { DSL.ifnull(DSL.field(DSL.name(it.column.name), String::class.java), "").eq(owner) }
            ?: if (owner.isEmpty()) DSL.trueCondition() else DSL.falseCondition()
        return s.sql.update(GameSql.table(table)).set(GameSql.column(data), json)
            .where(GameSql.column(nameColumn).eq(name), ownerCondition, GameSql.column(data).eq(expected)).execute()
    }

    fun ofVehicles(s: GameSession, plates: Collection<String>): Map<String, Map<VehiclePart, String>> {
        // plate → part → stash name, only for parts the vehicle row has no column for
        val wanted = plates.filter { it.isNotBlank() }.distinct().associateWith { plate ->
            VehiclePart.entries.mapNotNull { part -> s.schema.vehicleStashName(part, plate)?.let { part to it } }.toMap()
        }.filterValues { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyMap()
        val table = s.schema.table(StashEntity) ?: return emptyMap()
        val name = s.schema.field(StashEntity.name, S)!!
        val data = s.schema.field(StashEntity.data, S)!!
        // Names compare like the column does (mostly without case), as the inventory finds its rows
        val rows = s.sql.select(name, data).from(GameSql.table(table, S))
            .where(name.`in`(wanted.values.flatMap { it.values }.distinct()), ownerOf(s.schema).eq("")).fetch()
            .mapNotNull { r -> (r.value1() ?: return@mapNotNull null).lowercase() to (r.value2() ?: return@mapNotNull null) }
            .toMap()
        return wanted.mapValues { (_, parts) -> parts.mapNotNull { (part, stash) -> rows[stash.lowercase()]?.let { part to it } }.toMap() }
            .filterValues { it.isNotEmpty() }
    }

    /** `owner` with `NULL` read as `''`: both mean "shared". Without an owner field every stash is shared. */
    private fun ownerOf(schema: GameSchema): Field<String> =
        schema.field(StashEntity.owner, S)?.let { DSL.ifnull(it, "") } ?: DSL.inline("")

    private fun usable(schema: GameSchema): Boolean = schema.hasAll(StashEntity.name, StashEntity.data)

    private fun select(s: GameSession, withData: Boolean): SelectJoinStep<Record>? {
        val schema = s.schema
        val table = schema.table(StashEntity) ?: return null
        if (!usable(schema)) return null
        val data = schema.field(StashEntity.data, S)!!
        val fields = mutableListOf<Field<*>>(
            schema.field(StashEntity.name, S)!!.`as`(StashEntity.name.key),
            ownerOf(schema).`as`(OWNER_ALIAS),
            DSL.field("json_length({0})", String::class.java, data).`as`(ITEM_COUNT),
        )
        schema.field(StashEntity.lastUpdated, S)?.let { fields += it.`as`(StashEntity.lastUpdated.key) }
        if (withData) fields += data.`as`(StashEntity.data.key)
        val canJoin = canJoinOwner(schema)
        if (canJoin) {
            fields += schema.field(CharacterEntity.firstName, OWNER)!!.`as`(OWNER_FIRST)
            fields += schema.field(CharacterEntity.lastName, OWNER)!!.`as`(OWNER_LAST)
        }
        val query = s.sql.select(fields).from(GameSql.table(table, S))
        return if (canJoin) joinOwner(schema, query) else query
    }

    /** The owner's name needs the character table with key and name, and an owner field on the stash. */
    private fun canJoinOwner(schema: GameSchema): Boolean =
        schema.table(CharacterEntity) != null && schema.hasAll(CharacterEntity.id, CharacterEntity.firstName, CharacterEntity.lastName) &&
            schema.has(StashEntity.owner)

    /** Left join of the owner's character row; only after [canJoinOwner]. */
    private fun joinOwner(schema: GameSchema, query: SelectJoinStep<Record>): SelectJoinStep<Record> =
        query.leftJoin(GameSql.table(schema.table(CharacterEntity)!!, OWNER))
            .on(GameSql.same(schema, schema.resolve(CharacterEntity.id)!!, OWNER, schema.resolve(StashEntity.owner)!!, S))

    private fun conditions(schema: GameSchema, filter: StashFilter): List<Condition> = buildList {
        val canJoin = canJoinOwner(schema)
        if (!filter.name.isNullOrBlank()) add(schema.field(StashEntity.name, S)!!.like("%${escapeLike(filter.name.trim())}%"))
        if (!filter.ownerName.isNullOrBlank()) {
            add(
                if (!canJoin) DSL.falseCondition()
                else DSL.concat(schema.field(CharacterEntity.firstName, OWNER)!!, DSL.inline(" "), schema.field(CharacterEntity.lastName, OWNER)!!)
                    .like("%${escapeLike(filter.ownerName.trim())}%")
            )
        }
        if (!filter.item.isNullOrBlank()) {
            // ox_inventory stores compact JSON ("name":"bread", no spaces); a table scan, only on an explicit search.
            add(schema.field(StashEntity.data, S)!!.like("%\"name\":\"${escapeLike(filter.item.trim())}\"%"))
        }
        when (filter.link) {
            StashLink.CHARACTER -> add(if (canJoin) schema.field(CharacterEntity.id, OWNER)!!.isNotNull else DSL.falseCondition())
            StashLink.SHARED -> add(ownerOf(schema).eq(""))
            null -> Unit
        }
    }

    /** `%`, `_` and `\` literally: a search for `job_stash` must not turn `_` into a wildcard. */
    private fun escapeLike(value: String): String = value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun stash(r: Record) = GameStash(
        name = r.textOf(StashEntity.name.key)!!,
        owner = r.textOf(OWNER_ALIAS).orEmpty(),
        ownerFirstName = r.textOf(OWNER_FIRST),
        ownerLastName = r.textOf(OWNER_LAST),
        itemCount = r.intOf(ITEM_COUNT),
        lastUpdated = r.textOf(StashEntity.lastUpdated.key),
        data = r.textOf(StashEntity.data.key),
    )
}
