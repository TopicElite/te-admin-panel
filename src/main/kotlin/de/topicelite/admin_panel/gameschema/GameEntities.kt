package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.Translatable

private val TEXT_TYPES = setOf("varchar", "char", "tinytext", "text", "mediumtext", "longtext")
private val INTEGER_TYPES = setOf("tinyint", "smallint", "mediumint", "int", "bigint", "bit")

/** `dateOfBirth` → `date-of-birth`, the form of a message key part. */
internal fun messageKeyPart(name: String): String = name.replace(Regex("[A-Z]")) { "-" + it.value.lowercase() }

/**
 * What kind of value a logical field holds. [columnTypes] are the `DATA_TYPE`s of `information_schema.columns`
 * that can hold it; a field mapped into a JSON document is not checked against them.
 */
enum class FieldType(val columnTypes: Set<String>) : Translatable {
    TEXT(TEXT_TYPES),
    INTEGER(INTEGER_TYPES),
    NUMBER(INTEGER_TYPES + setOf("decimal", "double", "float")),
    JSON(TEXT_TYPES + "json"),
    DATE(setOf("date", "datetime", "timestamp") + TEXT_TYPES),
    DATETIME(setOf("datetime", "timestamp", "date")),
    /** A code or id that scripts keep as text or as a number (status `0`/`1` or `'admitted'`, a Discord id). */
    CODE(TEXT_TYPES + INTEGER_TYPES + "enum");

    override val labelKey: String get() = "game-schema.field-type.${name.lowercase()}"
}

/** A panel function that needs a field, shown on the database page next to it ([GameField.usedBy]). */
enum class GameFunction : Translatable {
    CHARACTER_LIST, CHARACTER_FILE, PLAYER_CHARACTERS, CHANGE_NAME, CHANGE_BIRTHDATE, CHARACTER_SLOTS, LOGIN_EVENTS,
    FACTIONS, ECONOMY, BUNDLES, JOB_LABELS, GRADE_LABELS, VEHICLES, CHARACTER_VEHICLES, VEHICLE_FILE, CHANGE_PLATE,
    DELETE_VEHICLE, PARKING, CHANGE_NUMBER, SEARCH, STASHES, INVENTORY_FALLBACK, IMMIGRATION, MULTIJOB, ITEM_LABELS,
    VEHICLE_MODEL_NAMES;

    override val labelKey: String get() = "game-schema.function.${name.lowercase().replace('_', '-')}"
}

/**
 * One logical field of a [GameEntity]. [usedBy] names the panel functions that need it, shown on the database
 * page next to the field. [references] points at the key of another entity (`character.id`) and makes the field
 * a join key. [values] makes it a field with fixed logical values (the immigration status): logical value → the
 * stored values meant when the mapping names no translation ([ValueMap]).
 *
 * The name on screen is the message [labelKey] (`game-schema.field.<entity>.<field>`, checked by
 * `GameSchemaMessagesTest`); exports and YAML keep the technical [key].
 */
data class GameField(
    val entity: String,
    val key: String,
    val type: FieldType,
    val required: Boolean = false,
    val isKey: Boolean = false,
    val usedBy: List<GameFunction> = emptyList(),
    val references: String? = null,
    val values: Map<String, List<String>> = emptyMap(),
) : Translatable {
    val path: String get() = "$entity.$key"

    override val labelKey: String get() = "game-schema.field.${messageKeyPart(entity)}.${messageKeyPart(key)}"
}

/**
 * A logical entity of the game database (character, vehicle, job …). Which table and columns hold it on a server is
 * decided by the schema mapping, never here. Every field of an entity lives in the entity's table, so a query on
 * one entity never needs a join; relations between entities go through [GameField.references].
 * The name on screen is the message [labelKey] (`game-schema.entity.<key>`).
 */
abstract class GameEntity(val key: String) : Translatable {
    private val declared = mutableListOf<GameField>()
    val fields: List<GameField> get() = declared

    override val labelKey: String get() = "game-schema.entity.${messageKeyPart(key)}"

    protected fun key(
        key: String,
        type: FieldType = FieldType.TEXT,
        usedBy: List<GameFunction> = emptyList(),
        references: String? = null,
    ) = add(GameField(this.key, key, type, required = true, isKey = true, usedBy = usedBy, references = references))

    protected fun field(
        key: String,
        type: FieldType = FieldType.TEXT,
        required: Boolean = false,
        usedBy: List<GameFunction> = emptyList(),
        references: String? = null,
        values: Map<String, List<String>> = emptyMap(),
    ) = add(GameField(this.key, key, type, required, usedBy = usedBy, references = references, values = values))

    private fun add(field: GameField): GameField = field.also { declared += it }

    fun field(key: String): GameField? = declared.firstOrNull { it.key == key }
}

object CharacterEntity : GameEntity("character") {
    val id = key("id", usedBy = listOf(GameFunction.CHARACTER_LIST, GameFunction.CHARACTER_FILE, GameFunction.VEHICLES))
    val license = field("license", usedBy = listOf(GameFunction.PLAYER_CHARACTERS))
    val firstName = field("firstName", required = true, usedBy = listOf(GameFunction.CHARACTER_LIST, GameFunction.CHANGE_NAME))
    val lastName = field("lastName", required = true, usedBy = listOf(GameFunction.CHARACTER_LIST, GameFunction.CHANGE_NAME))
    val dateOfBirth = field("dateOfBirth", FieldType.DATE, usedBy = listOf(GameFunction.CHARACTER_FILE, GameFunction.CHANGE_BIRTHDATE))
    val job = field("job", usedBy = listOf(GameFunction.CHARACTER_LIST, GameFunction.FACTIONS), references = "job.name")
    val jobGrade = field("jobGrade", FieldType.INTEGER, usedBy = listOf(GameFunction.CHARACTER_FILE, GameFunction.FACTIONS))
    /**
     * Name of the job and of the grade as the character row keeps them (QBCore/Qbox: `players.job` JSON). Read only
     * when the job tables give no label: those come from the framework's job list, this is a copy from the last save.
     */
    val jobLabel = field("jobLabel", usedBy = listOf(GameFunction.JOB_LABELS))
    val jobGradeLabel = field("jobGradeLabel", usedBy = listOf(GameFunction.GRADE_LABELS))
    val cash = field("cash", FieldType.NUMBER, usedBy = listOf(GameFunction.CHARACTER_FILE))
    val bank = field("bank", FieldType.NUMBER, usedBy = listOf(GameFunction.CHARACTER_FILE, GameFunction.ECONOMY))
    val blackMoney = field("blackMoney", FieldType.NUMBER, usedBy = listOf(GameFunction.CHARACTER_FILE))
    val inventory = field("inventory", FieldType.JSON, usedBy = listOf(GameFunction.CHARACTER_FILE, GameFunction.BUNDLES))
    /**
     * Status document of the character (ESX `users.metadata`, QBCore/Qbox `players.metadata`): health, armour, and on
     * QBCore/Qbox `isdead`/`inlaststand`, read for the character file. Not mapped = those values stay empty.
     */
    val metadata = field("metadata", FieldType.JSON, usedBy = listOf(GameFunction.CHARACTER_FILE))
    val lastSeen = field("lastSeen", FieldType.DATETIME, usedBy = listOf(GameFunction.CHARACTER_LIST))
    /** Slot number where the framework keeps it in an own column (QBCore `players.cid`); ESX has it in the key. */
    val slot = field("slot", FieldType.INTEGER, usedBy = listOf(GameFunction.CHARACTER_LIST, GameFunction.LOGIN_EVENTS))
}

/**
 * How many characters a player may have, where a multicharacter script keeps it in the database
 * (`multicharacter_slots` of esx_multicharacter, `zsx_multicharacter_slots`). Not mapped = no slot functions.
 */
object CharacterSlotsEntity : GameEntity("characterSlots") {
    val license = key("license", usedBy = listOf(GameFunction.CHARACTER_SLOTS))
    val amount = field("amount", FieldType.INTEGER, required = true, usedBy = listOf(GameFunction.CHARACTER_SLOTS))
}

object JobEntity : GameEntity("job") {
    val name = key("name", usedBy = listOf(GameFunction.JOB_LABELS))
    val label = field("label", usedBy = listOf(GameFunction.JOB_LABELS))
}

object JobGradeEntity : GameEntity("jobGrade") {
    val job = field("job", required = true, references = "job.name", usedBy = listOf(GameFunction.GRADE_LABELS))
    val grade = field("grade", FieldType.INTEGER, required = true, usedBy = listOf(GameFunction.GRADE_LABELS))
    val label = field("label", usedBy = listOf(GameFunction.GRADE_LABELS))
}

/**
 * Item definitions where the server keeps them in the database (ESX: table `items`). QBCore, Qbox and ox_inventory
 * define items in Lua: not mapped = the character file shows the item names instead of their labels.
 */
object ItemEntity : GameEntity("item") {
    val name = key("name", usedBy = listOf(GameFunction.ITEM_LABELS))
    val label = field("label", usedBy = listOf(GameFunction.ITEM_LABELS))
}

object VehicleEntity : GameEntity("vehicle") {
    val plate = key("plate", usedBy = listOf(GameFunction.VEHICLES, GameFunction.CHANGE_PLATE, GameFunction.DELETE_VEHICLE))
    val owner = field("owner", required = true, references = "character.id", usedBy = listOf(GameFunction.CHARACTER_VEHICLES))
    val model = field("model", usedBy = listOf(GameFunction.VEHICLES))
    val modelFallback = field("modelFallback", usedBy = listOf(GameFunction.VEHICLES))
    val props = field("props", FieldType.JSON, usedBy = listOf(GameFunction.VEHICLE_FILE, GameFunction.CHANGE_PLATE))
    val type = field("type", usedBy = listOf(GameFunction.VEHICLES))
    val stored = field("stored", FieldType.INTEGER, usedBy = listOf(GameFunction.VEHICLES, GameFunction.PARKING))
    val garage = field("garage", usedBy = listOf(GameFunction.VEHICLES, GameFunction.PARKING))
    val trunk = field("trunk", FieldType.JSON, usedBy = listOf(GameFunction.VEHICLE_FILE))
    val glovebox = field("glovebox", FieldType.JSON, usedBy = listOf(GameFunction.VEHICLE_FILE))
    val body = field("body", FieldType.NUMBER, usedBy = listOf(GameFunction.VEHICLE_FILE))
    val engine = field("engine", FieldType.NUMBER, usedBy = listOf(GameFunction.VEHICLE_FILE))
    val fuel = field("fuel", FieldType.NUMBER, usedBy = listOf(GameFunction.VEHICLE_FILE))
}

/**
 * Spawn names of the vehicle models a server knows, where a script keeps them in the database (esx_vehicleshop:
 * table `vehicles`). ESX stores the model of an owned vehicle only as a hash in the props JSON; the panel hashes
 * these names (`VehicleModelHash`) to show the name instead. Not mapped = a hash stays a hash.
 */
object VehicleModelEntity : GameEntity("vehicleModel") {
    val model = key("model", usedBy = listOf(GameFunction.VEHICLE_MODEL_NAMES))
}

object ImpoundEntity : GameEntity("impound") {
    val plate = key("plate", usedBy = listOf(GameFunction.VEHICLE_FILE))
    val reason = field("reason", usedBy = listOf(GameFunction.VEHICLE_FILE))
    val releaseAt = field("releaseAt", FieldType.DATETIME, usedBy = listOf(GameFunction.VEHICLE_FILE))
    val permanent = field("permanent", FieldType.INTEGER, usedBy = listOf(GameFunction.VEHICLE_FILE))
    val fee = field("fee", FieldType.NUMBER, usedBy = listOf(GameFunction.VEHICLE_FILE))
}

object PhoneEntity : GameEntity("phone") {
    val number = key("number", usedBy = listOf(GameFunction.CHARACTER_FILE, GameFunction.CHANGE_NUMBER, GameFunction.SEARCH))
    val owner = field("owner", required = true, references = "character.id", usedBy = listOf(GameFunction.CHARACTER_FILE, GameFunction.CHANGE_NUMBER))
}

object StashEntity : GameEntity("stash") {
    val name = key("name", usedBy = listOf(GameFunction.STASHES))
    val owner = field("owner", usedBy = listOf(GameFunction.STASHES))
    val data = field("data", FieldType.JSON, required = true, usedBy = listOf(GameFunction.STASHES, GameFunction.INVENTORY_FALLBACK))
    val lastUpdated = field("lastUpdated", FieldType.DATETIME, usedBy = listOf(GameFunction.STASHES))
}

/**
 * Immigration of a character: whether an officer let it in yet. Kept by an immigration script of the server (a
 * column next to the character, or a table of its own); no framework has it. Not mapped = the immigration page
 * shows a hint and the waiting list comes from te_bridge alone.
 */
object ImmigrationEntity : GameEntity("immigration") {
    const val WAITING = "waiting"
    const val ADMITTED = "admitted"
    const val DENIED = "denied"

    val character = key("character", references = "character.id",
        usedBy = listOf(GameFunction.IMMIGRATION, GameFunction.CHARACTER_LIST))
    val status = field("status", FieldType.CODE, required = true, usedBy = listOf(GameFunction.IMMIGRATION, GameFunction.CHARACTER_LIST),
        values = linkedMapOf(WAITING to listOf("0", "false", WAITING), ADMITTED to listOf("1", "true", ADMITTED), DENIED to listOf(DENIED)))
    val officer = field("officer", FieldType.CODE, usedBy = listOf(GameFunction.CHARACTER_FILE))
    val decidedAt = field("decidedAt", FieldType.DATETIME, usedBy = listOf(GameFunction.CHARACTER_FILE))
    val note = field("note", usedBy = listOf(GameFunction.CHARACTER_FILE))
}

/**
 * One job a character holds in a multijob script: one row per character and job. The framework's job of the
 * character ([CharacterEntity.job]) marks which of them is active. Kept by the script, never by a framework; the
 * panel only reads it here and changes it through te_bridge (area `multijob`), because such scripts keep the
 * employments in memory. Not mapped = the jobs of a character and the second jobs in the factions are missing.
 */
object EmploymentEntity : GameEntity("employment") {
    const val SUSPENDED = "suspended"
    const val EMPLOYED = "employed"
    const val JOB = "job"
    const val GANG = "gang"

    val character = field("character", required = true, references = "character.id",
        usedBy = listOf(GameFunction.MULTIJOB, GameFunction.FACTIONS))
    val job = field("job", required = true, references = "job.name", usedBy = listOf(GameFunction.MULTIJOB, GameFunction.FACTIONS))
    /** A code: scripts keep the grade as a number or as text holding one. */
    val grade = field("grade", FieldType.CODE, required = true, usedBy = listOf(GameFunction.MULTIJOB, GameFunction.FACTIONS))
    val suspended = field("suspended", FieldType.CODE, usedBy = listOf(GameFunction.MULTIJOB, GameFunction.FACTIONS),
        values = linkedMapOf(SUSPENDED to listOf("1", "true", SUSPENDED), EMPLOYED to listOf("0", "false", EMPLOYED)))
    val dutySeconds = field("dutySeconds", FieldType.NUMBER, usedBy = listOf(GameFunction.MULTIJOB))
    val dutyCount = field("dutyCount", FieldType.INTEGER, usedBy = listOf(GameFunction.MULTIJOB))
    val hiredAt = field("hiredAt", FieldType.DATETIME, usedBy = listOf(GameFunction.MULTIJOB))
    val lastSeen = field("lastSeen", FieldType.DATETIME, usedBy = listOf(GameFunction.MULTIJOB))
    /**
     * Kind of the row where the table holds jobs and gangs alike (Qbox `player_groups.type`): only rows of kind
     * [JOB] count as employments. Not mapped = every row is a job.
     */
    val kind = field("kind", FieldType.CODE, usedBy = listOf(GameFunction.MULTIJOB, GameFunction.FACTIONS),
        values = linkedMapOf(JOB to listOf(JOB), GANG to listOf(GANG)))
}

object GameEntities {
    val all: List<GameEntity> = listOf(
        CharacterEntity, CharacterSlotsEntity, JobEntity, JobGradeEntity, ItemEntity, VehicleEntity, VehicleModelEntity, ImpoundEntity, PhoneEntity, StashEntity,
        ImmigrationEntity, EmploymentEntity,
    )

    fun byKey(key: String): GameEntity? = all.firstOrNull { it.key == key }

    fun field(path: String): GameField? {
        val (entity, field) = path.split('.', limit = 2).takeIf { it.size == 2 } ?: return null
        return byKey(entity)?.field(field)
    }
}
