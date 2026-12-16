package de.topicelite.admin_panel.scriptmodules.world

import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.JobVec3
import org.springframework.stereotype.Service

/**
 * Welt aus `te_world` (Karten-Blips, NPCs, Fahrstühle) — siehe `docs/jobs-world.md`.
 *
 * Wie bei den Jobs: **lesen direkt aus der Game-DB, schreiben nur über den FiveM-Server**
 * ([FiveMApiService.worldSave]/[FiveMApiService.worldDelete] → `te_staff` → `exports.te_world`).
 * `te_world` hält alles im Speicher und schickt jede Änderung sofort an alle Clients — ein
 * DB-Write daran vorbei wäre bis zum Neustart unsichtbar. Kein DB-Fallback.
 *
 * `null` heißt „Game-DB nicht erreichbar", nicht „leer".
 */
@Service
class FiveMWorldService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val fiveMApiService: FiveMApiService,
) {
    private val mapper = jacksonObjectMapper()

    /** Die Tabellen von `te_world` gibt es in der Game-DB (`null` = nicht erreichbar). */
    fun installed(): Boolean? =
        fiveMMySQLService.onQuery(
            """
            SELECT COUNT(*) FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('te_world_blips', 'te_world_npcs', 'te_world_elevators')
            """.trimIndent()
        ) { rs -> rs.next() && rs.getInt(1) == 3 }

    // ══════════════ Lesen ══════════════

    fun blips(): List<WorldBlip>? =
        fiveMMySQLService.onQuery("SELECT * FROM te_world_blips ORDER BY title, id") { rs ->
            buildList<WorldBlip> {
                while (rs.next()) add(
                    WorldBlip(
                        id = rs.getLong("id"), title = rs.getString("title") ?: "",
                        sprite = rs.getInt("sprite"), colour = rs.getInt("colour"), scale = rs.getDouble("scale"),
                        coords = JobVec3(rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z")),
                        shortRange = rs.getBoolean("short_range"), enabled = rs.getBoolean("enabled"),
                        updatedBy = rs.getString("updated_by"),
                    )
                )
            }
        }

    fun npcs(): List<WorldNpc>? =
        fiveMMySQLService.onQuery("SELECT * FROM te_world_npcs ORDER BY label, id") { rs ->
            buildList<WorldNpc> {
                while (rs.next()) add(
                    WorldNpc(
                        id = rs.getLong("id"), label = rs.getString("label") ?: "", model = rs.getString("model") ?: "",
                        coords = JobVec3(rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z")),
                        heading = rs.getDouble("heading"), scenario = rs.getString("scenario") ?: "",
                        enabled = rs.getBoolean("enabled"), updatedBy = rs.getString("updated_by"),
                    )
                )
            }
        }

    fun elevators(): List<WorldElevator>? =
        fiveMMySQLService.onQuery("SELECT * FROM te_world_elevators ORDER BY name, id") { rs ->
            buildList<WorldElevator> {
                while (rs.next()) add(
                    WorldElevator(
                        id = rs.getLong("id"), name = rs.getString("name") ?: "",
                        floors = parseFloors(rs.getString("floors")),
                        direct = runCatching { rs.getBoolean("direct") }.getOrDefault(false),
                        enabled = rs.getBoolean("enabled"), updatedBy = rs.getString("updated_by"),
                    )
                )
            }
        }

    /**
     * Bevölkerung (`te_world_population`, eine Zeile). `null` = Tabelle fehlt oder DB nicht erreichbar — beides
     * zeigt die Seite als Hinweis.
     */
    fun population(): WorldPopulation? {
        val exists = fiveMMySQLService.onQuery(
            "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'te_world_population'"
        ) { rs -> rs.next() && rs.getInt(1) == 1 }
        if (exists != true) return null
        return fiveMMySQLService.onQuery("SELECT * FROM te_world_population WHERE id = 1") { rs ->
            if (!rs.next()) null else WorldPopulation(
                peds = rs.getInt("peds"), traffic = rs.getInt("traffic"),
                parked = rs.getInt("parked"), scenario = rs.getInt("scenario"),
                boats = rs.getBoolean("boats"), garbage = rs.getBoolean("garbage"),
                randomCops = rs.getBoolean("random_cops"),
                dispatchPolice = rs.getBoolean("dispatch_police"),
                dispatchAmbulance = rs.getBoolean("dispatch_ambulance"),
                dispatchFire = rs.getBoolean("dispatch_fire"),
                onesyncPopulation = rs.getString("onesync_population"),
                updatedBy = rs.getString("updated_by"),
            )
        }
    }

    private fun parseFloors(json: String?): List<WorldFloor> {
        val node = runCatching { mapper.readTree(json ?: "[]") }.getOrNull() ?: return emptyList()
        if (!node.isArray) return emptyList()
        return node.map { f: JsonNode ->
            WorldFloor(
                label = f.path("label").asText(""),
                coords = JobVec3(f.path("x").asDouble(), f.path("y").asDouble(), f.path("z").asDouble()),
                heading = f.path("heading").asDouble(0.0),
                description = f.path("description").asText(""),
                jobs = f.path("jobs").takeIf { it.isObject }?.properties()?.associate { (k, v) -> k to v.asInt(0) }.orEmpty(),
                arrivalOnly = f.path("arrivalOnly").asBoolean(false),
            )
        }
    }

    // ══════════════ Schreiben (nur über den FiveM-Server) ══════════════

    data class Actor(val name: String, val id: String)

    /** Floors from the dialog that can't be saved; [reason] names the first faulty floor. */
    class InvalidFloors(val reason: UiMessage) : IllegalArgumentException(reason.toString())

    fun saveBlip(id: Long?, title: String, sprite: Int, colour: Int, scale: Double, c: List<Double>,
                 shortRange: Boolean, enabled: Boolean, actor: Actor): FiveMCallResult {
        val n = mapper.createObjectNode().apply {
            if (id != null) put("id", id)
            put("title", title); put("sprite", sprite); put("colour", colour); put("scale", scale)
            put("x", c[0]); put("y", c[1]); put("z", c[2])
            put("shortRange", shortRange); put("enabled", enabled)
        }
        return fiveMApiService.worldSave("blip", mapper.writeValueAsString(n), actor.name, actor.id)
    }

    fun saveNpc(id: Long?, label: String, model: String, c: List<Double>, heading: Double, scenario: String,
                enabled: Boolean, actor: Actor): FiveMCallResult {
        val n = mapper.createObjectNode().apply {
            if (id != null) put("id", id)
            put("label", label); put("model", model)
            put("x", c[0]); put("y", c[1]); put("z", c[2]); put("heading", heading)
            put("scenario", scenario); put("enabled", enabled)
        }
        return fiveMApiService.worldSave("npc", mapper.writeValueAsString(n), actor.name, actor.id)
    }

    fun saveElevator(id: Long?, name: String, floors: List<WorldFloor>, direct: Boolean, enabled: Boolean,
                     actor: Actor): FiveMCallResult {
        val n = mapper.createObjectNode().apply {
            if (id != null) put("id", id)
            put("name", name); put("direct", direct); put("enabled", enabled)
            putArray("floors").apply {
                floors.forEach { f ->
                    val o = addObject().put("label", f.label).put("x", f.coords.x).put("y", f.coords.y).put("z", f.coords.z)
                        .put("heading", f.heading).put("description", f.description).put("arrivalOnly", f.arrivalOnly)
                    if (f.jobs.isNotEmpty()) o.putObject("jobs").apply { f.jobs.forEach { (k, v) -> put(k, v) } }
                }
            }
        }
        return fiveMApiService.worldSave("elevator", mapper.writeValueAsString(n), actor.name, actor.id)
    }

    fun savePopulation(p: WorldPopulation, actor: Actor): FiveMCallResult {
        val n = mapper.createObjectNode().apply {
            put("peds", p.peds); put("traffic", p.traffic); put("parked", p.parked); put("scenario", p.scenario)
            put("boats", p.boats); put("garbage", p.garbage); put("randomCops", p.randomCops)
            put("dispatchPolice", p.dispatchPolice); put("dispatchAmbulance", p.dispatchAmbulance)
            put("dispatchFire", p.dispatchFire)
        }
        return fiveMApiService.worldSave("population", mapper.writeValueAsString(n), actor.name, actor.id)
    }

    fun delete(kind: String, id: Long, actor: Actor): FiveMCallResult =
        fiveMApiService.worldDelete(kind, id, actor.name, actor.id)

    companion object {
        private val mapper = jacksonObjectMapper()

        private val JOB_NAME = Regex("^[A-Za-z0-9_-]{1,50}$")

        /**
         * Jobsperre aus dem Formular: `ambulance:0, police 2` (Trenner `,` `;` oder Zeilenumbruch,
         * Rang nach `:` `=` oder Leerzeichen, ohne Rang = 0). Dieselbe Regel wie `TeWorldClean.jobs` in
         * `te_world/server/validate.lua`. `null` = ungültig.
         */
        fun parseJobs(text: String): Map<String, Int>? {
            val out = linkedMapOf<String, Int>()
            for (part in text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }) {
                val m = Regex("^([^\\s:=]+)\\s*[:=\\s]?\\s*(-?\\d*)$").find(part) ?: return null
                val name = m.groupValues[1]
                if (!JOB_NAME.matches(name)) return null
                out[name] = (m.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 1000)
            }
            return if (out.size > 20) null else out
        }

        /**
         * Etagen aus dem Dialog (`floorsJson`, von world.js aus den Zeilen gebaut):
         * `[{label, x, y, z, heading, description, jobs, arrivalOnly}]`, jobs als Text.
         * Leere Zeilen sind dort schon weggelassen. [defaultLabel] benennt eine Etage ohne Bezeichnung (Nummer ab 1);
         * der Name geht so ins Spiel.
         * @return Etagen, oder [InvalidFloors] mit der Nummer der ersten fehlerhaften Etage
         */
        fun parseFloorsJson(json: String?, defaultLabel: (Int) -> String): Result<List<WorldFloor>> {
            val node = runCatching { mapper.readTree(json ?: "[]") }.getOrNull()
            if (node == null || !node.isArray) return Result.failure(InvalidFloors(UiMessage("world.error.floors-missing")))
            val out = mutableListOf<WorldFloor>()
            node.forEachIndexed { i, f ->
                val x = f.path("x").asText("").toDoubleOrNull()
                val y = f.path("y").asText("").toDoubleOrNull()
                val z = f.path("z").asText("").toDoubleOrNull()
                if (x == null || y == null || z == null)
                    return Result.failure(InvalidFloors(UiMessage("world.error.floor-position", (i + 1).toString())))
                val label = f.path("label").asText("").trim().ifBlank { defaultLabel(i + 1) }.take(60)
                val jobs = parseJobs(f.path("jobs").asText(""))
                    ?: return Result.failure(InvalidFloors(UiMessage("world.error.floor-jobs", (i + 1).toString())))
                out += WorldFloor(
                    label, JobVec3(x, y, z), f.path("heading").asText("0").toDoubleOrNull() ?: 0.0,
                    description = f.path("description").asText("").trim().take(100),
                    jobs = jobs,
                    arrivalOnly = f.path("arrivalOnly").asBoolean(false),
                )
            }
            return Result.success(out)
        }
    }
}
