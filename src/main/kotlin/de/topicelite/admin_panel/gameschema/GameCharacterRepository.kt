package de.topicelite.admin_panel.gameschema

import org.jooq.Condition
import org.jooq.Field
import org.jooq.Record
import org.jooq.SelectJoinStep
import org.jooq.exception.DataAccessException
import org.jooq.impl.DSL
import org.springframework.stereotype.Component
import java.time.LocalDate

/** One character as the mapping reads it. Fields the server does not have stay `null`. */
data class GameCharacter(
    val id: CharacterId,
    val firstName: String,
    val lastName: String,
    val dateOfBirth: String?,
    val job: String?,
    val jobLabel: String?,
    val jobGrade: Int?,
    val jobGradeLabel: String?,
    val cash: Long?,
    val bank: Long?,
    val blackMoney: Long?,
    val lastSeen: String?,
    val phoneNumber: String?,
    /** The player key as the framework stores it (`license:<hash>`), only where it has its own column. */
    val license: String? = null,
    /** [dateOfBirth] read with the field's format (`DateFormat.read`); `null` when it fits none. */
    val birthDate: LocalDate? = null,
    /**
     * License hash of the player (lower case): from the key where its format holds one, else from [license];
     * `null` when neither has one.
     */
    val licenseHash: String? = null,
    /** Slot of the character ([CharacterIds.slotOf]): from the key, the `slot` column, or 1 without multicharacter. */
    val slot: Int? = null,
)

/** Search terms of the character list; each one is a case-insensitive "contains". */
data class CharacterFilter(
    val firstName: String? = null,
    val lastName: String? = null,
    val job: String? = null,
    /**
     * Part of the license hash or of the character key (`char1:<hash>`, a QBCore/Qbox `citizenid`): matches the
     * license column where the framework has one, or the key.
     */
    val licenseHash: String? = null,
) {
    val isEmpty: Boolean get() = listOf(firstName, lastName, job, licenseHash).all { it.isNullOrBlank() }
}

/** How much of a character a query reads: the list needs no phone and no rank label. */
enum class CharacterDetail { LIST, FULL }

/**
 * Characters of the main server's game database, read and written through the schema mapping
 * (`docs/game-database.md`). Every method answers `null` when the database cannot be asked.
 */
@Component
class GameCharacterRepository(private val sessions: GameSessions) {
    fun search(filter: CharacterFilter, limit: Int, offset: Int = 0, detail: CharacterDetail = CharacterDetail.LIST): List<GameCharacter>? =
        sessions.onPrimary("Charaktersuche") { CharacterQueries.search(it, filter, limit, offset, detail) }

    fun count(filter: CharacterFilter): Long? = sessions.onPrimary("Charakterzählung") { CharacterQueries.count(it, filter) }

    fun find(id: CharacterId): GameCharacter? = sessions.onPrimary("Charakter laden") { CharacterQueries.find(it, id) }

    /** Several characters in one query; keys without a row are missing in the result. */
    fun findAll(ids: Collection<CharacterId>): List<GameCharacter>? = sessions.onPrimary("Charaktere laden") { CharacterQueries.findAll(it, ids) }

    /** "Vorname Nachname" or the key contains [term] (without case), sorted by last and first name. */
    fun searchByNameOrKey(term: String, limit: Int): List<GameCharacter>? =
        sessions.onPrimary("Charaktersuche nach Name oder Kennung") { CharacterQueries.searchByNameOrKey(it, term, limit) }

    /** All characters of one player (license hash, hex only). */
    fun findByLicenseHash(hash: String): List<GameCharacter>? =
        sessions.onPrimary("Charaktere eines Spielers") { CharacterQueries.findByLicenseHash(it, hash) }

    /** Raw inventory text (`character.inventory`); `null` without such a field, without the row or on an error. */
    fun inventory(id: CharacterId): String? = sessions.onPrimary("Inventar laden") { CharacterQueries.inventory(it, id) }

    /**
     * Raw status document (`character.metadata`) per character key; characters without a row or without a value are
     * missing. `null` when the field is not mapped or the database cannot be asked.
     */
    fun metadata(ids: Collection<CharacterId>): Map<String, String>? =
        sessions.onPrimary("Metadaten laden") { CharacterQueries.metadata(it, ids) }

    /**
     * Reads the inventory of [id] locked (`SELECT … FOR UPDATE`) and writes what [change] answers, in one
     * transaction: [change] gets the raw text (empty for an empty column, `null` without the row). `null` when the
     * inventory is no plain column of the mapping or the statement fails; then nothing is written.
     */
    fun <T> changeInventory(id: CharacterId, change: (String?) -> InventoryChange<T>): T? =
        sessions.onPrimary("Inventar ändern (gesperrt)") { s ->
            s.sql.transactionResult { cfg -> CharacterQueries.changeInventory(GameSession(DSL.using(cfg), s.schema), id, change) }
        }

    /** Number of changed rows. */
    fun updateInventory(id: CharacterId, json: String): Int? =
        sessions.onPrimary("Inventar ändern") { CharacterQueries.update(it, id, mapOf(CharacterEntity.inventory to json)) }

    /**
     * Sets the active job directly in the character row: only where job and rank are plain columns (ESX). On
     * QBCore they are JSON with label and pay inside, which only the framework fills right, so `null` there.
     */
    fun updateJob(id: CharacterId, job: String, grade: Int): Int? = sessions.onPrimary("Job setzen") { s ->
        val plain = listOf(CharacterEntity.job, CharacterEntity.jobGrade).all { s.schema.resolve(it)?.json == null && s.schema.has(it) }
        if (!plain) return@onPrimary null
        CharacterQueries.update(s, id, mapOf(CharacterEntity.job to job, CharacterEntity.jobGrade to grade))
    }

    /** Number of changed rows. */
    fun updateName(id: CharacterId, firstName: String, lastName: String): Int? =
        sessions.onPrimary("Name ändern") { CharacterQueries.update(it, id, mapOf(CharacterEntity.firstName to firstName, CharacterEntity.lastName to lastName)) }

    /** Writes [date] in the format of the mapping; the text as written, `null` when nothing was written. */
    fun updateDateOfBirth(id: CharacterId, date: LocalDate): String? = sessions.onPrimary("Geburtsdatum ändern") { s ->
        val text = CharacterQueries.dateOfBirthText(s.schema, date) ?: return@onPrimary null
        CharacterQueries.update(s, id, mapOf(CharacterEntity.dateOfBirth to text))?.let { text }
    }
}

/** What [GameCharacterRepository.changeInventory] does with the inventory it read: write [json] (`null` = nothing), answer [result]. */
data class InventoryChange<T>(val json: String?, val result: T)

/** The queries behind [GameCharacterRepository], on any [GameSession] (the tests use their own). */
object CharacterQueries {
    private const val C = "c"
    private const val JOB = "j"
    private const val GRADE = "g"
    private const val PHONE = "p"
    /** Labels from the job tables; the copies on the character row keep their field keys (`jobLabel`, `jobGradeLabel`). */
    private const val JOB_LABEL = "joinedJobLabel"
    private const val GRADE_LABEL = "joinedGradeLabel"
    private const val PHONE_NUMBER = "phoneNumber"

    private val LIST_FIELDS = listOf(
        CharacterEntity.id, CharacterEntity.firstName, CharacterEntity.lastName, CharacterEntity.job, CharacterEntity.lastSeen, CharacterEntity.slot,
        CharacterEntity.jobLabel,
    )
    private val FULL_FIELDS = LIST_FIELDS + listOf(
        CharacterEntity.license, CharacterEntity.dateOfBirth, CharacterEntity.jobGrade, CharacterEntity.cash, CharacterEntity.bank, CharacterEntity.blackMoney,
        CharacterEntity.jobGradeLabel,
    )

    fun search(s: GameSession, filter: CharacterFilter, limit: Int, offset: Int, detail: CharacterDetail): List<GameCharacter>? {
        val from = select(s, detail) ?: return null
        val schema = s.schema
        return from.where(conditions(schema, filter))
            .orderBy(listOfNotNull(schema.field(CharacterEntity.lastName), schema.field(CharacterEntity.firstName)))
            .limit(limit).offset(offset)
            .fetch().map { character(it, schema) }
    }

    fun count(s: GameSession, filter: CharacterFilter): Long? {
        val table = s.schema.table(CharacterEntity) ?: return null
        if (!s.schema.has(CharacterEntity.id)) return null
        return s.sql.selectCount().from(GameSql.table(table, C)).where(conditions(s.schema, filter)).fetchOne(0, Long::class.javaObjectType)
    }

    fun find(s: GameSession, id: CharacterId): GameCharacter? {
        val key = s.schema.field(CharacterEntity.id) ?: return null
        return select(s, CharacterDetail.FULL)?.where(key.eq(id.value))?.limit(1)?.fetchOne()?.let { character(it, s.schema) }
    }

    fun findAll(s: GameSession, ids: Collection<CharacterId>): List<GameCharacter>? {
        if (ids.isEmpty()) return emptyList()
        val key = s.schema.field(CharacterEntity.id) ?: return null
        return select(s, CharacterDetail.FULL)?.where(key.`in`(ids.map { it.value }.distinct()))?.fetch()?.map { character(it, s.schema) }
    }

    /** Characters whose active job is exactly one of [jobs]; `null` when the job is not mapped. */
    fun withJobs(s: GameSession, jobs: Collection<String>): List<GameCharacter>? {
        if (jobs.isEmpty()) return emptyList()
        val job = s.schema.field(CharacterEntity.job) ?: return null
        return select(s, CharacterDetail.FULL)?.where(job.`in`(jobs.distinct()))?.fetch()?.map { character(it, s.schema) }
    }

    /** Key and active job of every character in one of [jobs], for counting; `null` when not mapped. */
    fun keysWithJobs(s: GameSession, jobs: Collection<String>): List<Pair<String, String>>? {
        if (jobs.isEmpty()) return emptyList()
        val table = s.schema.table(CharacterEntity) ?: return null
        val key = s.schema.field(CharacterEntity.id) ?: return null
        val job = s.schema.field(CharacterEntity.job) ?: return null
        return s.sql.select(key.`as`("id"), job.`as`("job")).from(GameSql.table(table, C)).where(job.`in`(jobs.distinct())).fetch()
            .mapNotNull { r -> (r.textOf("id") ?: return@mapNotNull null) to (r.textOf("job") ?: return@mapNotNull null) }
    }

    fun searchByNameOrKey(s: GameSession, term: String, limit: Int): List<GameCharacter>? {
        val schema = s.schema
        val first = schema.field(CharacterEntity.firstName) ?: return null
        val last = schema.field(CharacterEntity.lastName) ?: return null
        val key = schema.field(CharacterEntity.id) ?: return null
        val like = "%${term.trim()}%"
        val condition = DSL.lower(DSL.concat(first, DSL.inline(" "), last)).like(DSL.lower(DSL.`val`(like))).or(key.like(like))
        return select(s, CharacterDetail.FULL)?.where(condition)?.orderBy(last, first)?.limit(limit)?.fetch()?.map { character(it, schema) }
    }

    fun findByLicenseHash(s: GameSession, hash: String): List<GameCharacter>? {
        require(HEX.matches(hash)) { "Lizenz-Hash nur hexadezimal" }
        val license = s.schema.field(CharacterEntity.license)
        val key = s.schema.field(CharacterEntity.id) ?: return null
        val format = s.schema.characterIdFormat
        val condition = license?.`in`(LicenseIds.forms(hash))
            ?: format.allFor(hash).map { it.value }.takeIf { it.isNotEmpty() }?.let { key.`in`(it) }
            ?: return emptyList()
        return select(s, CharacterDetail.FULL)?.where(condition)?.orderBy(key)?.fetch()?.map { character(it, s.schema) }
    }

    fun inventory(s: GameSession, id: CharacterId): String? {
        val table = s.schema.table(CharacterEntity) ?: return null
        val key = s.schema.field(CharacterEntity.id) ?: return null
        val inventory = s.schema.field(CharacterEntity.inventory) ?: return null
        return s.sql.select(inventory).from(GameSql.table(table, C)).where(key.eq(id.value)).limit(1)
            .fetchOne()?.value1()?.takeUnless { it == "null" }
    }

    fun metadata(s: GameSession, ids: Collection<CharacterId>): Map<String, String>? {
        if (ids.isEmpty()) return emptyMap()
        val table = s.schema.table(CharacterEntity) ?: return null
        val key = s.schema.field(CharacterEntity.id) ?: return null
        val metadata = s.schema.field(CharacterEntity.metadata) ?: return null
        return s.sql.select(key, metadata).from(GameSql.table(table, C)).where(key.`in`(ids.map { it.value }.distinct())).fetch()
            .mapNotNull { r -> (r.value1() ?: return@mapNotNull null) to (r.value2()?.takeUnless { it.isBlank() || it == "null" } ?: return@mapNotNull null) }
            .toMap()
    }

    fun <T> changeInventory(s: GameSession, id: CharacterId, change: (String?) -> InventoryChange<T>): T? {
        val table = s.schema.table(CharacterEntity) ?: return null
        val key = s.schema.resolve(CharacterEntity.id)?.takeIf { it.json == null } ?: return null
        val inventory = s.schema.resolve(CharacterEntity.inventory)?.takeIf { it.json == null } ?: return null
        val row = s.sql.select(GameSql.text(inventory)).from(GameSql.table(table)).where(GameSql.column(key).eq(id.value))
            .limit(1).forUpdate().fetchOne()
        val answer = change(row?.let { it.value1().orEmpty() })
        val json = answer.json ?: return answer.result
        val changed = update(s, id, mapOf(CharacterEntity.inventory to json))
        // Thrown inside the transaction: rolls back, the repository answers null.
        if (changed != 1) throw DataAccessException("Inventar von ${id.value}: $changed Zeilen geändert statt 1")
        return answer.result
    }

    /** [date] as the mapping writes it: its format, or ISO without one; `null` when the server has no such field. */
    fun dateOfBirthText(schema: GameSchema, date: LocalDate): String? =
        schema.resolve(CharacterEntity.dateOfBirth)?.let { (it.format ?: DateFormat.ISO).format(date) }

    /** Writes plain columns directly and fields inside JSON with `JSON_SET`; only fields the server has. */
    fun update(s: GameSession, id: CharacterId, values: Map<GameField, Any?>): Int? {
        val table = s.schema.table(CharacterEntity) ?: return null
        val key = s.schema.resolve(CharacterEntity.id)?.takeIf { it.json == null } ?: return null
        val resolved = values.mapKeys { (field, _) -> s.schema.resolve(field) ?: return null }
        return s.sql.update(GameSql.table(table)).set(GameSql.assignments(resolved))
            .where(GameSql.column(key).eq(id.value)).execute()
    }

    private fun select(s: GameSession, detail: CharacterDetail): SelectJoinStep<Record>? {
        val schema = s.schema
        val table = schema.table(CharacterEntity) ?: return null
        if (!schema.hasAll(CharacterEntity.id, CharacterEntity.firstName, CharacterEntity.lastName)) return null
        val fields = (if (detail == CharacterDetail.FULL) FULL_FIELDS else LIST_FIELDS)
            .mapNotNull { f -> schema.field(f)?.`as`(f.key) }
            .toMutableList<Field<*>>()
        val job = schema.field(CharacterEntity.job)
        val jobName = schema.resolve(JobEntity.name)
        val jobLabel = schema.resolve(JobEntity.label)
        val joinJob = job != null && jobName != null && jobLabel != null
        if (joinJob) fields += GameSql.text(jobLabel, JOB).`as`(JOB_LABEL)

        val grade = schema.field(CharacterEntity.jobGrade)
        val gradeFields = listOf(JobGradeEntity.job, JobGradeEntity.grade, JobGradeEntity.label).mapNotNull(schema::resolve)
        val joinGrade = detail == CharacterDetail.FULL && job != null && grade != null && gradeFields.size == 3
        if (joinGrade) fields += GameSql.text(gradeFields[2], GRADE).`as`(GRADE_LABEL)

        val phoneNumber = schema.resolve(PhoneEntity.number)
        val phoneOwner = schema.resolve(PhoneEntity.owner)
        val joinPhone = detail == CharacterDetail.FULL && phoneNumber != null && phoneOwner != null
        if (joinPhone) fields += GameSql.text(phoneNumber, PHONE).`as`(PHONE_NUMBER)

        var query: SelectJoinStep<Record> = s.sql.select(fields).from(GameSql.table(table, C))
        if (joinPhone) {
            query = query.leftJoin(GameSql.table(phoneNumber.table, PHONE))
                .on(GameSql.same(schema, schema.resolve(CharacterEntity.id)!!, C, phoneOwner, PHONE))
        }
        if (joinJob) {
            query = query.leftJoin(GameSql.table(jobName.table, JOB)).on(GameSql.same(schema, schema.resolve(CharacterEntity.job)!!, C, jobName, JOB))
        }
        if (joinGrade) {
            query = query.leftJoin(GameSql.table(gradeFields[0].table, GRADE))
                .on(GameSql.same(schema, schema.resolve(CharacterEntity.job)!!, C, gradeFields[0], GRADE).and(GameSql.text(gradeFields[1], GRADE).eq(grade)))
        }
        return query
    }

    private fun conditions(schema: GameSchema, filter: CharacterFilter): List<Condition> = buildList {
        fun contains(field: GameField, term: String?) {
            if (term.isNullOrBlank()) return
            val value = schema.field(field) ?: run { add(DSL.falseCondition()); return }
            add(DSL.lower(value).like(DSL.lower(DSL.`val`("%${term.trim()}%"))))
        }
        contains(CharacterEntity.firstName, filter.firstName)
        contains(CharacterEntity.lastName, filter.lastName)
        contains(CharacterEntity.job, filter.job)
        if (!filter.licenseHash.isNullOrBlank()) {
            val term = DSL.lower(DSL.`val`("%${filter.licenseHash.trim()}%"))
            val matches = listOfNotNull(schema.field(CharacterEntity.license), schema.field(CharacterEntity.id))
                .map { DSL.lower(it).like(term) }
            add(if (matches.isEmpty()) DSL.falseCondition() else DSL.or(matches))
        }
    }

    private fun character(r: Record, schema: GameSchema): GameCharacter {
        val id = CharacterId(r.textOf(CharacterEntity.id.key)!!)
        val format = schema.characterIdFormat
        val license = r.textOf(CharacterEntity.license.key)
        return character(r, schema, id).copy(
            licenseHash = format.licenseHash(id.value) ?: LicenseIds.hashOf(license),
            slot = format.slot(id.value) ?: r.intOf(CharacterEntity.slot.key) ?: if (format.multiCharacter) null else 1,
        )
    }

    private fun character(r: Record, schema: GameSchema, id: CharacterId) = GameCharacter(
        id = id,
        firstName = r.textOf(CharacterEntity.firstName.key).orEmpty(),
        lastName = r.textOf(CharacterEntity.lastName.key).orEmpty(),
        dateOfBirth = r.textOf(CharacterEntity.dateOfBirth.key),
        job = r.textOf(CharacterEntity.job.key),
        jobLabel = r.textOf(JOB_LABEL) ?: r.textOf(CharacterEntity.jobLabel.key),
        jobGrade = r.intOf(CharacterEntity.jobGrade.key),
        jobGradeLabel = r.textOf(GRADE_LABEL) ?: r.textOf(CharacterEntity.jobGradeLabel.key),
        cash = r.longOf(CharacterEntity.cash.key),
        bank = r.longOf(CharacterEntity.bank.key),
        blackMoney = r.longOf(CharacterEntity.blackMoney.key),
        lastSeen = r.textOf(CharacterEntity.lastSeen.key),
        phoneNumber = r.textOf(PHONE_NUMBER),
        license = r.textOf(CharacterEntity.license.key),
        birthDate = DateFormat.read(r.textOf(CharacterEntity.dateOfBirth.key), schema.resolve(CharacterEntity.dateOfBirth)?.format),
    )

    private val HEX = Regex("^[a-fA-F0-9]{1,64}$")
}

/** [field] read as text from the character table under the alias `c`; `null` when the server has no such field. */
internal fun GameSchema.field(field: GameField, alias: String = "c"): Field<String>? = resolve(field)?.let { GameSql.text(it, alias) }
