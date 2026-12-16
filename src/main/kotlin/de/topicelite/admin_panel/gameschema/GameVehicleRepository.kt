package de.topicelite.admin_panel.gameschema

import org.jooq.Condition
import org.jooq.Field
import org.jooq.Record
import org.jooq.SelectJoinStep
import org.jooq.impl.DSL
import org.springframework.stereotype.Component

/** Unsigned model hash → spawn name on a session (`VehicleModelQueries.byHash`, cached: `VehicleModelNames.of`). */
typealias ModelNames = (GameSession) -> Map<Long, String>

/** One vehicle as the mapping reads it. Fields the server does not have stay `null`. */
data class GameVehicle(
    /** Trimmed: MySQL pads a `CHAR` plate with spaces, and the padded value matches no later `WHERE`. */
    val plate: String,
    val owner: String?,
    val ownerFirstName: String?,
    val ownerLastName: String?,
    /**
     * Spawn name of the model: the model field, the fallback field when that is empty, or the name found for a
     * stored hash ([VehicleModel]). `null` when nothing is mapped or the hash has no name, see [modelHash].
     */
    val model: String?,
    val type: String?,
    /** 0 out, 1 parked, 2 impounded (`docs/game-database.md`). */
    val stored: Int?,
    val garage: String?,
    val trunk: String? = null,
    val glovebox: String? = null,
    val body: Double? = null,
    val engine: Double? = null,
    val fuel: Double? = null,
    val impoundReason: String? = null,
    val impoundReleaseAt: String? = null,
    val impoundPermanent: Int? = null,
    val impoundFee: Long? = null,
    /** The stored model hash when no name was found for it (ESX without a vehicle list); `null` otherwise. */
    val modelHash: Long? = null,
)

/**
 * Vehicles of the main server's game database through the schema mapping (`docs/game-database.md`). Every
 * method answers `null` when the database cannot be asked.
 */
@Component
class GameVehicleRepository(private val sessions: GameSessions) {
    private val modelNames = VehicleModelNames()

    fun search(plate: String?, ownerName: String?, limit: Int, offset: Int = 0): List<GameVehicle>? =
        sessions.onPrimary("Fahrzeugsuche") { VehicleQueries.search(it, plate, ownerName, limit, offset, modelNames::of) }

    fun count(plate: String?, ownerName: String?): Long? = sessions.onPrimary("Fahrzeugzählung") { VehicleQueries.count(it, plate, ownerName) }

    fun find(plate: String): GameVehicle? = sessions.onPrimary("Fahrzeug laden") { VehicleQueries.find(it, plate, modelNames::of) }

    /** All vehicles of one owner (character key, `job:<name>` for a fleet), sorted by plate, with trunk and glovebox. */
    fun ownedBy(owner: String): List<GameVehicle>? = sessions.onPrimary("Fahrzeuge eines Besitzers") { VehicleQueries.ownedBy(it, owner, modelNames::of) }

    /** Sets the state and, when [garage] is given, the garage. Number of changed rows. */
    fun updateStored(plate: String, stored: Int, garage: String?): Int? =
        sessions.onPrimary("Fahrzeug einparken") { VehicleQueries.update(it, plate, buildMap { put(VehicleEntity.stored, stored); garage?.let { g -> put(VehicleEntity.garage, g) } }) }

    /** Moves a parked vehicle to another garage; changes nothing when it is not parked. */
    fun updateGarageIfParked(plate: String, garage: String): Int? =
        sessions.onPrimary("Fahrzeug umparken") { VehicleQueries.update(it, plate, mapOf(VehicleEntity.garage to garage), whenStored = PARKED) }

    /**
     * Garage names already used in the garage column, at most 200, sorted (the choice without a garage script,
     * `GarageDirectory`). Empty when the server maps no garage column.
     */
    fun garageNames(): List<String>? = sessions.onPrimary("Garagennamen") { VehicleQueries.garageNames(it) }

    /**
     * Hands the vehicle [plate] from [from] to [to], only while [from] still owns it; with [park] it is set parked
     * as well (where the server has a state field). Number of changed rows.
     */
    fun transfer(plate: String, from: String, to: String, park: Boolean = false): Int? =
        sessions.onPrimary("Fahrzeug übertragen") { VehicleQueries.transfer(it, plate, from, to, park) }

    /** Plain update of fields the server has (trunk, glovebox …). Number of changed rows. */
    fun update(plate: String, values: Map<GameField, Any?>): Int? =
        sessions.onPrimary("Fahrzeug ändern") { VehicleQueries.update(it, plate, values) }

    companion object {
        const val OUT = 0
        const val PARKED = 1
        const val IMPOUNDED = 2
    }
}

/**
 * The queries behind [GameVehicleRepository], on any [GameSession]. A stored model hash is named through [ModelNames]
 * (read only when a row holds a hash); the repository passes a cached one.
 */
object VehicleQueries {
    private const val V = "v"
    private const val OWNER = "o"
    private const val IMPOUND = "i"
    private const val OWNER_FIRST = "ownerFirstName"
    private const val OWNER_LAST = "ownerLastName"
    private const val GARAGE_NAME_LIMIT = 200

    private val LIST_FIELDS = listOf(
        VehicleEntity.plate, VehicleEntity.owner, VehicleEntity.stored, VehicleEntity.garage, VehicleEntity.type,
        VehicleEntity.model, VehicleEntity.modelFallback,
    )
    private val DETAIL_FIELDS = LIST_FIELDS + listOf(VehicleEntity.trunk, VehicleEntity.glovebox, VehicleEntity.body, VehicleEntity.engine, VehicleEntity.fuel)
    private val IMPOUND_FIELDS = listOf(ImpoundEntity.reason, ImpoundEntity.releaseAt, ImpoundEntity.permanent, ImpoundEntity.fee)

    fun search(
        s: GameSession, plate: String?, ownerName: String?, limit: Int, offset: Int,
        names: ModelNames = VehicleModelQueries::byHash,
    ): List<GameVehicle>? {
        val query = select(s, LIST_FIELDS, withImpound = false) ?: return null
        val key = s.schema.field(VehicleEntity.plate, V)!!
        return vehicles(s, query.where(conditions(s.schema, plate, ownerName)).orderBy(key).limit(limit).offset(offset).fetch(), names)
    }

    /** Joins the owner only when the owner name is searched, like the list did before. */
    fun count(s: GameSession, plate: String?, ownerName: String?): Long? {
        val table = s.schema.table(VehicleEntity) ?: return null
        var from: SelectJoinStep<Record> = s.sql.select(listOf<Field<*>>(DSL.count())).from(GameSql.table(table, V))
        if (!ownerName.isNullOrBlank()) from = joinOwner(s.schema, from) ?: return 0L
        return from.where(conditions(s.schema, plate, ownerName)).fetchOne(0, Long::class.javaObjectType)
    }

    fun find(s: GameSession, plate: String, names: ModelNames = VehicleModelQueries::byHash): GameVehicle? {
        val key = s.schema.field(VehicleEntity.plate, V) ?: return null
        val row = select(s, DETAIL_FIELDS, withImpound = true)?.where(key.eq(plate))?.limit(1)?.fetchOne() ?: return null
        return vehicles(s, listOf(row), names).single()
    }

    fun ownedBy(s: GameSession, owner: String, names: ModelNames = VehicleModelQueries::byHash): List<GameVehicle>? {
        val query = select(s, DETAIL_FIELDS, withImpound = false) ?: return null
        val ownerField = s.schema.field(VehicleEntity.owner, V)!!
        return vehicles(s, query.where(ownerField.eq(owner)).orderBy(s.schema.field(VehicleEntity.plate, V)!!).fetch(), names)
    }

    /** Rows to vehicles; the model names are read once, and only when a row holds a hash. */
    private fun vehicles(s: GameSession, rows: List<Record>, names: ModelNames): List<GameVehicle> {
        val byHash by lazy { names(s) }
        return rows.map { r ->
            val raw = r.textOf(VehicleEntity.model.key)?.takeIf { it.isNotBlank() } ?: r.textOf(VehicleEntity.modelFallback.key)
            val model = VehicleModel.of(raw) { byHash }
            vehicle(r).copy(model = model.name, modelHash = model.hash)
        }
    }

    fun garageNames(s: GameSession): List<String>? {
        val table = s.schema.table(VehicleEntity) ?: return null
        val garage = s.schema.resolve(VehicleEntity.garage) ?: return emptyList()
        val field = GameSql.text(garage, V)
        return s.sql.selectDistinct(field).from(GameSql.table(table, V))
            .where(field.isNotNull).and(field.ne(""))
            .orderBy(field).limit(GARAGE_NAME_LIMIT)
            .fetch().mapNotNull { it.value1()?.trim()?.takeIf(String::isNotEmpty) }.distinct()
    }

    fun update(s: GameSession, plate: String, values: Map<GameField, Any?>, whenStored: Int? = null): Int? {
        val table = s.schema.table(VehicleEntity) ?: return null
        val key = s.schema.resolve(VehicleEntity.plate)?.takeIf { it.json == null } ?: return null
        val resolved = values.mapKeys { (field, _) -> s.schema.resolve(field) ?: return null }
        var condition: Condition = GameSql.column(key).eq(plate)
        if (whenStored != null) {
            val stored = s.schema.resolve(VehicleEntity.stored) ?: return null
            condition = condition.and(GameSql.column(stored).eq(whenStored))
        }
        return s.sql.update(GameSql.table(table)).set(GameSql.assignments(resolved)).where(condition).execute()
    }

    fun transfer(s: GameSession, plate: String, from: String, to: String, park: Boolean): Int? {
        val table = s.schema.table(VehicleEntity) ?: return null
        val key = s.schema.resolve(VehicleEntity.plate)?.takeIf { it.json == null } ?: return null
        val owner = s.schema.resolve(VehicleEntity.owner)?.takeIf { it.json == null } ?: return null
        val values = buildMap<ResolvedField, Any?> {
            put(owner, to)
            if (park) s.schema.resolve(VehicleEntity.stored)?.takeIf { it.json == null }?.let { put(it, GameVehicleRepository.PARKED) }
        }
        return s.sql.update(GameSql.table(table)).set(GameSql.assignments(values))
            .where(GameSql.column(key).eq(plate), GameSql.column(owner).eq(from)).execute()
    }

    private fun select(s: GameSession, wanted: List<GameField>, withImpound: Boolean): SelectJoinStep<Record>? {
        val schema = s.schema
        val table = schema.table(VehicleEntity) ?: return null
        if (!schema.hasAll(VehicleEntity.plate, VehicleEntity.owner)) return null
        val fields = wanted.mapNotNull { f -> schema.field(f, V)?.`as`(f.key) }.toMutableList<Field<*>>()
        val ownerFirst = schema.resolve(CharacterEntity.firstName)
        val ownerLast = schema.resolve(CharacterEntity.lastName)
        val canJoinOwner = ownerFirst != null && ownerLast != null && schema.has(CharacterEntity.id)
        if (canJoinOwner) {
            fields += GameSql.text(ownerFirst, OWNER).`as`(OWNER_FIRST)
            fields += GameSql.text(ownerLast, OWNER).`as`(OWNER_LAST)
        }
        val impoundPlate = schema.resolve(ImpoundEntity.plate)
        val joinImpound = withImpound && impoundPlate != null
        if (joinImpound) IMPOUND_FIELDS.forEach { f -> schema.field(f, IMPOUND)?.let { fields += it.`as`("impound_${f.key}") } }

        var query: SelectJoinStep<Record> = s.sql.select(fields).from(GameSql.table(table, V))
        if (canJoinOwner) query = joinOwner(schema, query)!!
        if (joinImpound) {
            query = query.leftJoin(GameSql.table(impoundPlate.table, IMPOUND))
                .on(GameSql.text(impoundPlate, IMPOUND).eq(schema.field(VehicleEntity.plate, V)!!))
        }
        return query
    }

    private fun joinOwner(schema: GameSchema, query: SelectJoinStep<Record>): SelectJoinStep<Record>? {
        val characterTable = schema.table(CharacterEntity) ?: return null
        val characterId = schema.resolve(CharacterEntity.id) ?: return null
        val owner = schema.resolve(VehicleEntity.owner) ?: return null
        return query.leftJoin(GameSql.table(characterTable, OWNER)).on(GameSql.same(schema, characterId, OWNER, owner, V))
    }

    private fun conditions(schema: GameSchema, plate: String?, ownerName: String?): List<Condition> = buildList {
        if (!plate.isNullOrBlank()) {
            val key = schema.field(VehicleEntity.plate, V)!!
            add(DSL.lower(key).like(DSL.lower(DSL.`val`("%${plate.trim()}%"))))
        }
        if (!ownerName.isNullOrBlank()) {
            val first = schema.field(CharacterEntity.firstName, OWNER)
            val last = schema.field(CharacterEntity.lastName, OWNER)
            add(
                if (first == null || last == null) DSL.falseCondition()
                else DSL.lower(DSL.concat(first, DSL.inline(" "), last)).like(DSL.lower(DSL.`val`("%${ownerName.trim()}%")))
            )
        }
    }

    private fun vehicle(r: Record) = GameVehicle(
        plate = r.textOf(VehicleEntity.plate.key)!!.trimEnd(),
        owner = r.textOf(VehicleEntity.owner.key),
        ownerFirstName = r.textOf(OWNER_FIRST),
        ownerLastName = r.textOf(OWNER_LAST),
        model = null,
        type = r.textOf(VehicleEntity.type.key),
        stored = r.intOf(VehicleEntity.stored.key),
        garage = r.textOf(VehicleEntity.garage.key),
        trunk = r.textOf(VehicleEntity.trunk.key),
        glovebox = r.textOf(VehicleEntity.glovebox.key),
        body = r.doubleOf(VehicleEntity.body.key),
        engine = r.doubleOf(VehicleEntity.engine.key),
        fuel = r.doubleOf(VehicleEntity.fuel.key),
        impoundReason = r.textOf("impound_reason"),
        impoundReleaseAt = r.textOf("impound_releaseAt"),
        impoundPermanent = r.intOf("impound_permanent"),
        impoundFee = r.longOf("impound_fee"),
    )
}
