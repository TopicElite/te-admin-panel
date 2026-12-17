package de.topicelite.admin_panel.scriptmodules.jobs

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameschema.CharacterEntity
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameSessions
import de.topicelite.admin_panel.gameschema.GameSql
import de.topicelite.admin_panel.gameschema.field
import de.topicelite.admin_panel.gameschema.intOf
import de.topicelite.admin_panel.gameschema.textOf
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import de.topicelite.admin_panel.services.fivem.FiveMSqlBackupService
import de.topicelite.admin_panel.services.fivem.SqlScope
import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/**
 * Jobs aus `te_jobs` — siehe `docs/jobs-world.md`.
 *
 * **Lesen direkt aus der Game-DB (Tabellen von `te_jobs`), Schreiben nur über den FiveM-Server**
 * ([FiveMApiService.jobSave] u. a. → `te_bridge` → `te_staff` → `exports.te_jobs`). `te_jobs` hält alles im Speicher,
 * schreibt Jobs ins Framework und verteilt Änderungen an die Clients; ein DB-Write am Server vorbei wäre im Spiel
 * bis zum Neustart unsichtbar. Einen DB-Fallback gibt es deshalb bewusst nicht.
 *
 * Mitglieder kommen aus den Charakteren über die Schema-Zuordnung (Felder `job`/`jobGrade`), auf jedem Framework.
 * Online characters count with their live job from the server ([FiveMApiService.fetchOnlineCharacters]) and are left
 * out of the database count: ESX and QBCore save the job late. Server unreachable = database only, `membersLive = false`.
 *
 * `null` heißt durchgehend „Game-DB nicht erreichbar" und wird nicht zu einer leeren Liste verschluckt.
 */
@Service
class FiveMJobService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMApiService: FiveMApiService,
    private val sqlBackupService: FiveMSqlBackupService,
    private val sessions: GameSessions,
) {
    private val mapper = jacksonObjectMapper()

    /** Die Tabellen von `te_jobs` gibt es in der Game-DB (`null` = nicht erreichbar). */
    fun tablesPresent(): Boolean? =
        fiveMMySQLService.onQuery(
            """
            SELECT COUNT(*) FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('te_jobs', 'te_jobs_grades', 'te_jobs_points')
            """.trimIndent()
        ) { rs -> rs.next() && rs.getInt(1) == 3 }

    // ══════════════ Lesen ══════════════

    fun listJobs(): List<JobListItem>? {
        data class Row(val name: String, val label: String, val whitelisted: Boolean, val managed: Boolean, val type: JobType)

        val rows = fiveMMySQLService.onQuery("SELECT name, label, whitelisted, managed, data FROM te_jobs ORDER BY name") { rs ->
            buildList<Row> {
                while (rs.next()) add(Row(
                    rs.getString("name"),
                    rs.getString("label") ?: rs.getString("name"),
                    rs.getBoolean("whitelisted"),
                    rs.getBoolean("managed"),
                    parseSettings(rs.getString("data")).type,
                ))
            }
        } ?: return null

        val grades = fiveMMySQLService.onQuery("SELECT job_name, COUNT(*) AS c FROM te_jobs_grades GROUP BY job_name") { rs ->
            buildMap<String, Int> { while (rs.next()) put(rs.getString("job_name"), rs.getInt("c")) }
        } ?: emptyMap()
        val points = fiveMMySQLService.onQuery("SELECT job, COUNT(*) AS c FROM te_jobs_points GROUP BY job") { rs ->
            buildMap<String, Int> { while (rs.next()) put(rs.getString("job"), rs.getInt("c")) }
        } ?: emptyMap()
        val online = fiveMApiService.fetchOnlineCharacters()
        val members = memberCounts(rows.map { it.name }, online)

        return rows.map { r ->
            JobListItem(
                name = r.name,
                label = r.label,
                whitelisted = r.whitelisted,
                grades = grades[r.name] ?: 0,
                points = points[r.name] ?: 0,
                managed = r.managed,
                type = r.type,
                members = members[r.name] ?: 0,
                membersLive = online != null,
            )
        }
    }

    /** Types of all jobs in `te_jobs` (one cheap query for the faction ban hint), null without database. */
    fun jobTypes(): List<JobType>? =
        fiveMMySQLService.onQuery("SELECT data FROM te_jobs") { rs ->
            buildList<JobType> { while (rs.next()) add(parseSettings(rs.getString("data")).type) }
        }

    fun getJob(name: String): JobDetail? {
        data class Head(val name: String, val label: String, val whitelisted: Boolean, val managed: Boolean, val settings: JobSettings)

        val head = fiveMMySQLService.onQueryPrepared(
            "SELECT name, label, whitelisted, managed, data FROM te_jobs WHERE name = ?", name
        ) { rs ->
            listOf(if (rs.next()) Head(rs.getString("name"), rs.getString("label") ?: name, rs.getBoolean("whitelisted"),
                rs.getBoolean("managed"), parseSettings(rs.getString("data"))) else null)
        }?.firstOrNull() ?: return null

        val grades = fiveMMySQLService.onQueryPrepared(
            "SELECT grade, name, label, salary FROM te_jobs_grades WHERE job_name = ? ORDER BY grade", name
        ) { rs ->
            buildList<JobGrade> {
                while (rs.next()) add(JobGrade(rs.getInt("grade"), rs.getString("name"), rs.getString("label"), rs.getInt("salary")))
            }
        } ?: emptyList()

        val online = fiveMApiService.fetchOnlineCharacters()
        return JobDetail(
            name = head.name,
            label = head.label,
            whitelisted = head.whitelisted,
            managed = head.managed,
            grades = grades,
            settings = head.settings,
            points = loadPoints(name),
            membersByGrade = membersByGrade(name, online),
            membersLive = online != null,
        )
    }

    /** Charaktere je Job (aktiver Job), über die Schema-Zuordnung; [online] live, nicht doppelt aus der DB. */
    private fun memberCounts(jobs: List<String>, online: List<FiveMApiService.OnlineCharacter>?): Map<String, Int> {
        if (jobs.isEmpty()) return emptyMap()
        val fromDb = sessions.onPrimary<Map<String, Int>>("Mitglieder je Job") { s ->
            val table = s.schema.table(CharacterEntity) ?: return@onPrimary emptyMap()
            val job = s.schema.field(CharacterEntity.job) ?: return@onPrimary emptyMap()
            val offline = notOnline(s.schema.field(CharacterEntity.id), online)
            s.sql.select(job.`as`("job"), DSL.count().`as`("c")).from(GameSql.table(table, "c"))
                .where(job.`in`(jobs).and(offline)).groupBy(job).fetch()
                .mapNotNull { r -> r.textOf("job")?.let { it to (r.intOf("c") ?: 0) } }.toMap()
        } ?: emptyMap()
        val live = online.orEmpty().filter { it.job != null && it.job in jobs }.groupingBy { it.job!! }.eachCount()
        return (fromDb.keys + live.keys).associateWith { (fromDb[it] ?: 0) + (live[it] ?: 0) }
    }

    /** Wie viele Charaktere stehen auf welchem Rang (aktiver Job); [online] live, nicht doppelt aus der DB. */
    private fun membersByGrade(jobName: String, online: List<FiveMApiService.OnlineCharacter>?): Map<Int, Int> {
        val fromDb = sessions.onPrimary<Map<Int, Int>>("Mitglieder je Rang") { s ->
            val table = s.schema.table(CharacterEntity) ?: return@onPrimary emptyMap()
            val job = s.schema.field(CharacterEntity.job) ?: return@onPrimary emptyMap()
            val grade = s.schema.field(CharacterEntity.jobGrade) ?: return@onPrimary emptyMap()
            val offline = notOnline(s.schema.field(CharacterEntity.id), online)
            s.sql.select(grade.`as`("grade"), DSL.count().`as`("c")).from(GameSql.table(table, "c"))
                .where(job.eq(jobName).and(offline)).groupBy(grade).fetch()
                .mapNotNull { r -> r.intOf("grade")?.let { it to (r.intOf("c") ?: 0) } }.toMap()
        } ?: emptyMap()
        val live = online.orEmpty().filter { it.job == jobName }.groupingBy { it.grade ?: 0 }.eachCount()
        return (fromDb.keys + live.keys).associateWith { (fromDb[it] ?: 0) + (live[it] ?: 0) }
    }

    /** Leaves the online characters out of a database count (they count live); no key mapped or nobody online = all. */
    private fun notOnline(key: Field<String>?, online: List<FiveMApiService.OnlineCharacter>?): Condition {
        val ids = online.orEmpty().map { it.id }
        return if (key == null || ids.isEmpty()) DSL.noCondition() else key.notIn(ids)
    }

    private fun loadPoints(job: String): List<JobPoint> =
        fiveMMySQLService.onQueryPrepared(
            "SELECT * FROM te_jobs_points WHERE job = ? ORDER BY kind, id", job
        ) { rs ->
            buildList<JobPoint> {
                while (rs.next()) {
                    val kind = JobPointKind.fromLua(rs.getString("kind")) ?: continue
                    val data = runCatching { mapper.readTree(rs.getString("data") ?: "{}") }.getOrNull()
                    add(JobPoint(
                        id = rs.getLong("id"),
                        job = rs.getString("job"),
                        kind = kind,
                        label = rs.getString("label") ?: "",
                        x = rs.getDouble("x"), y = rs.getDouble("y"), z = rs.getDouble("z"),
                        heading = rs.getDouble("heading"),
                        radius = rs.getDouble("radius"),
                        minGrade = rs.getInt("min_grade"),
                        slots = data?.get("slots")?.asInt(),
                        maxWeight = data?.get("maxWeight")?.asInt(),
                        shared = data?.get("shared")?.asBoolean(true) ?: true,
                        global = data?.get("global")?.asBoolean(false) ?: false,
                        cooled = data?.get("cooled")?.asBoolean(false) ?: false,
                        stashName = data?.get("stashName")?.asText(),
                        updatedBy = rs.getString("updated_by"),
                    ))
                }
            }
        } ?: emptyList()

    private fun parseSettings(json: String?): JobSettings {
        val n: JsonNode = runCatching { mapper.readTree(json ?: "{}") }.getOrNull() ?: return JobSettings()
        return JobSettings(
            type = JobType.fromLua(n.get("type")?.asText()),
            bossGrades = n.get("bossGrades")?.takeIf { it.isArray }?.map { it.asText() } ?: emptyList(),
            services = n.get("services")?.takeIf { it.isObject }?.let(::parseServices),
        )
    }

    /** `te_jobs.data.services`, read with the same defaults as `TeJobsDirectory.clean` in te_jobs. */
    private fun parseServices(n: JsonNode): JobServices = JobServices(
        show = n.get("show")?.asBoolean(true) ?: true,
        call = n.get("call")?.asBoolean(true) ?: true,
        message = n.get("message")?.asBoolean(true) ?: true,
        place = n.get("place")?.takeIf { it.isTextual }?.asText().orEmpty(),
        blips = n.get("blips")?.takeIf { it.isArray }?.mapNotNull { b ->
            val x = b.get("x")?.takeIf { it.isNumber }?.asDouble()
            val y = b.get("y")?.takeIf { it.isNumber }?.asDouble()
            if (x == null || y == null) null else JobServiceBlip(x, y, b.get("title")?.asText().orEmpty())
        } ?: emptyList(),
        label = n.get("label")?.takeIf { it.isTextual }?.asText()?.trim().orEmpty(),
        logo = n.get("logo")?.takeIf { it.isTextual }?.asText()?.takeIf(JobServices::isLogoLink).orEmpty(),
        top = n.get("top")?.takeIf { it.isBoolean }?.asBoolean(),
        shop = n.get("shop")?.takeIf { it.isBoolean }?.asBoolean(),
        menu = n.get("menu")?.takeIf { it.isBoolean }?.asBoolean(),
        autoDuty = n.get("autoDuty")?.takeIf { it.isBoolean }?.asBoolean(),
    )

    // ══════════════ Fraktionssperre (te_jobs_faction_bans) ══════════════

    /** `reachable = false` heißt „DB nicht erreichbar oder te_jobs fehlt", nicht „keine Sperre". [until] in UTC (Panel-Regel). */
    data class FactionBanState(val reachable: Boolean, val until: LocalDateTime?)

    /**
     * Aktive Sperre eines Charakters. `te_jobs` schreibt `banned_until` mit `UTC_TIMESTAMP()`, also schon als UTC-Wanduhr
     * wie das Panel (`zeitzone.md`); JVM und Verbindung laufen in UTC, gelesen wird per `getObject` ohne Umrechnung.
     */
    fun getFactionBan(identifier: String): FactionBanState {
        if (tablesPresent() != true) return FactionBanState(false, null)
        val until = fiveMMySQLService.onQueryPrepared(
            "SELECT banned_until FROM te_jobs_faction_bans WHERE character_id = ? AND banned_until > UTC_TIMESTAMP() LIMIT 1",
            identifier
        ) { rs -> listOf(if (rs.next()) rs.getObject("banned_until", LocalDateTime::class.java) else null) }
            ?: return FactionBanState(false, null)
        return FactionBanState(true, until.first())
    }

    fun setFactionBan(id: CharacterId, days: Int, actor: Actor): FiveMCallResult =
        fiveMApiService.factionBanSet(id, days, actor.name, actor.id)

    fun removeFactionBan(id: CharacterId, actor: Actor): FiveMCallResult =
        fiveMApiService.factionBanRemove(id, actor.name, actor.id)

    // ══════════════ Schreiben (über den FiveM-Server) ══════════════

    /**
     * Ein Rang, wie er gespeichert werden soll. [from] = bisherige Rangnummer, `null` = neuer Rang.
     * Aus `from` baut `te_jobs` die Zuordnung alt → neu und nummeriert Spieler (über te_bridge) und die
     * Mindestränge der Standorte in einem Zug um (siehe `docs/jobs-world.md`).
     */
    data class GradeForm(val name: String, val label: String, val salary: Int, val from: Int?)

    /** Wer schreibt — landet in `updated_by` von `te_jobs`. */
    data class Actor(val name: String, val id: String)

    /** @param bossGrades Rang-Namen mit Boss-Recht; `null` = unverändert lassen. */
    fun saveJob(
        name: String, label: String, whitelisted: Boolean, grades: List<GradeForm>, actor: Actor,
        bossGrades: List<String>? = null,
    ): FiveMCallResult {
        val def = mapper.createObjectNode().apply {
            put("name", name)
            put("label", label)
            put("whitelisted", whitelisted)
            putArray("grades").apply {
                grades.forEach { g ->
                    addObject().put("name", g.name).put("label", g.label).put("salary", g.salary)
                        .apply { if (g.from != null) put("from", g.from) }
                }
            }
            if (bossGrades != null) putArray("bossGrades").apply { bossGrades.forEach { add(it) } }
        }
        return fiveMApiService.jobSave(mapper.writeValueAsString(def), actor.name, actor.id)
    }

    /**
     * Einstellungen in der Form, die `SaveJobSettings` in `te_jobs/server/jobs/exports.lua` prüft.
     * `services = false` drops the job's own entry of the services app (te_jobs falls back to its config).
     */
    fun saveSettings(name: String, s: JobSettings, actor: Actor): FiveMCallResult {
        val json = mapper.createObjectNode().apply {
            put("type", s.type.luaValue)
            putArray("bossGrades").apply { s.bossGrades.forEach { add(it) } }
            val sv = s.services
            if (sv == null) put("services", false) else putObject("services").apply {
                put("show", sv.show)
                put("call", sv.call)
                put("message", sv.message)
                put("place", sv.place)
                putArray("blips").apply { sv.blips.forEach { b -> addObject().put("x", b.x).put("y", b.y).put("title", b.title) } }
                // left out = te_jobs keeps the value of its config entry
                if (sv.label.isNotEmpty()) put("label", sv.label)
                if (sv.logo.isNotEmpty()) put("logo", sv.logo)
                sv.top?.let { put("top", it) }
                sv.shop?.let { put("shop", it) }
                sv.menu?.let { put("menu", it) }
                sv.autoDuty?.let { put("autoDuty", it) }
            }
        }
        return fiveMApiService.jobSettings(name, mapper.writeValueAsString(json), actor.name, actor.id)
    }

    data class PointForm(
        val id: Long?,
        val job: String,
        val kind: JobPointKind,
        val label: String,
        val coords: List<Double>,
        val radius: Double,
        val minGrade: Int,
        val slots: Int?,
        val maxWeight: Int?,
        val shared: Boolean,
        val global: Boolean,
        val cooled: Boolean,
    )

    fun savePoint(f: PointForm, actor: Actor): FiveMCallResult {
        val p = mapper.createObjectNode().apply {
            if (f.id != null) put("id", f.id)
            put("job", f.job)
            put("kind", f.kind.luaValue)
            put("label", f.label)
            put("x", f.coords[0]); put("y", f.coords[1]); put("z", f.coords[2])
            put("heading", f.coords.getOrElse(3) { 0.0 })
            put("radius", f.radius)
            put("minGrade", f.minGrade)
            putObject("data").apply {
                if (f.kind == JobPointKind.STASH) {
                    f.slots?.let { put("slots", it) }
                    f.maxWeight?.let { put("maxWeight", it) }
                    put("shared", f.shared)
                    put("global", f.global)
                    put("cooled", f.cooled)
                }
            }
        }
        return fiveMApiService.jobPointUpsert(mapper.writeValueAsString(p), actor.name, actor.id)
    }

    /** Ergebnis von [deleteJob]: [backupFile] ist der Dateiname des SQL-Backups (null = nicht gelöscht). */
    data class DeleteJobResult(val result: FiveMCallResult, val backupFile: String?)

    /**
     * Job löschen — mit Standorten und Lagerinhalten (`ox_inventory`).
     *
     * **Zuerst** das SQL-Backup aller Zeilen, die `te_jobs` (`DeleteJob` in `server/jobs/exports.lua`) und das Framework
     * danach löschen; scheitert das Backup, wird nichts gelöscht. Auf ESX gehören `jobs`/`job_grades` dazu.
     *
     * @throws java.io.IOException wenn das Backup nicht geschrieben werden kann
     */
    fun deleteJob(name: String, actor: Actor): DeleteJobResult {
        val stashNames = fiveMMySQLService.onQueryPrepared(
            "SELECT JSON_UNQUOTE(JSON_EXTRACT(data, '$.stashName')) FROM te_jobs_points WHERE job = ? AND kind = 'stash'", name
        ) { rs ->
            val names = mutableListOf<String>()
            while (rs.next()) {
                val n = rs.getString(1)
                if (!n.isNullOrBlank() && n != "null") names.add(n)
            }
            names
        }
            ?: throw java.io.IOException("game DB not reachable, stashes for the backup not readable")
        val existing = existingTables()
            ?: throw java.io.IOException("game DB not reachable, tables for the backup not readable")

        val scopes = buildList<SqlScope> {
            add(SqlScope("te_jobs", "name = ?", listOf(name)))
            add(SqlScope("te_jobs_grades", "job_name = ?", listOf(name)))
            add(SqlScope("te_jobs_points", "job = ?", listOf(name)))
            if ("jobs" in existing) add(SqlScope("jobs", "name = ?", listOf(name)))
            if ("job_grades" in existing) add(SqlScope("job_grades", "job_name = ?", listOf(name)))
            if (stashNames.isNotEmpty() && "ox_inventory" in existing) {
                add(SqlScope("ox_inventory", "name IN (${stashNames.joinToString(", ") { "?" }})", stashNames))
            }
        }
        val file = sqlBackupService.write(
            scopes,
            "job_${sqlBackupService.sanitizeFileName(name)}_backup",
            listOf("Job gelöscht: $name", "Von: ${actor.name} (${actor.id})", "Lager: ${stashNames.size}"),
            strict = true,
        )
        val result = fiveMApiService.jobDelete(name, actor.name, actor.id)
        return DeleteJobResult(result, file.fileName.toString())
    }

    fun deletePoint(id: Long, actor: Actor): FiveMCallResult =
        fiveMApiService.jobPointDelete(id, actor.name, actor.id)

    /** Tabellen der Game-DB (`null` = nicht erreichbar). */
    private fun existingTables(): Set<String>? =
        fiveMMySQLService.onQuery(
            "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()"
        ) { rs -> buildSet { while (rs.next()) add(rs.getString(1)) } }

    companion object {
        private val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

        /**
         * Zieht die Zahlen aus einer Koordinaten-Eingabe. Nimmt alles, was man aus dem Spiel kopiert:
         * `vector3(1.0, 2.0, 3.0)`, `vec4(…)`, `1.0 2.0 3.0` oder `{x=1.0, y=2.0, z=3.0}`.
         * Ziffern im Präfix (`vec3`, `vector4`) werden vorher entfernt.
         */
        fun parseCoords(text: String?): List<Double> {
            if (text.isNullOrBlank()) return emptyList()
            val cleaned = text.replace(Regex("(?i)vec(tor)?[34]"), " ")
            return NUMBER.findAll(cleaned).map { it.value.toDouble() }.toList()
        }
    }
}
