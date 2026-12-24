package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.gameschema.GameField
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.gameschema.SqlIdentifier
import de.topicelite.admin_panel.gameschema.VehicleEntity
import de.topicelite.admin_panel.gameschema.VehicleModelHash
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import de.topicelite.admin_panel.utils.LogRedaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.sql.ResultSet

/**
 * Faction fleet — the panel counterpart of the tab "Fleet" of `te_garage/server/fleet.lua`.
 *
 * > ⚠️ **This is no config but live stock.** Fleet vehicles are rows in the vehicle table of the **game database**
 * > (`owner = 'job:<job name>'`), one row = one physical vehicle. So there is no draft, no "Generate on test server"
 * > and no deploy: every change takes effect at once on the server whose database the panel uses.
 *
 * Writing the database directly is **allowed** here (unlike multijob): `fleet.lua` and `spawn.lua` query the table
 * fresh whenever a garage opens, there is no in-memory cache to invalidate. te_garage needs no restart.
 *
 * **Table and column names** come from the schema mapping of the main server (entity `vehicle`: table, `props`,
 * `stored`, `model`), with the ESX names where it maps nothing ([FleetTable]): ESX `owned_vehicles`/`vehicle`/`stored`,
 * QBCore/Qbox `player_vehicles`/`mods`/`state`. The columns te_garage adds itself (`owner`, `garage_id`, `type`,
 * `fuel`, `engine`, `body`, `nickname`, `min_grade`) have the same name on every framework; on QBCore/Qbox `owner` is
 * te_garage's own column next to `citizenid`, which stays `NULL` for a job vehicle (Qbox has a foreign key on it).
 *
 * The rules mirror the Lua script one to one, because otherwise the panel could create states the game cannot
 * resolve:
 *  - **Move and delete only while parked (`stored = 1`).** At `0` an entity stands in the world that would then have
 *    no row; at `2` an impound record would point at nothing.
 *  - **The target garage must be `kind = job`, have the same vehicle type and be open to the job** — otherwise the
 *    vehicle stands in a garage nobody may open, or a boat in a car garage.
 *  - **Plates are never reused.** ox_inventory keeps trunk and glovebox by plate; a recycled plate inherits them.
 */
@Service
class FiveMFleetService(
    private val mysql: FiveMMySQLService,
    private val garageConfig: GarageConfig,
    private val schemaService: GameSchemaService,
) {
    private val logger = LoggerFactory.getLogger(FiveMFleetService::class.java)
    private val random = SecureRandom()

    /** GTA shows no more than 8 characters (`PLATE_MAX_LEN` in `fleet.lua`). */
    private val plateMaxLen = 8

    /** Message when te_garage has not set up its columns on this server. */
    private val NOT_SET_UP = UiMessage("garages.fleet.result.not-set-up")

    /**
     * Valid `nativeType` values for `CreateVehicleServerSetter`. With the value in the props a motorbike spawns
     * correctly in a `car` garage; otherwise `spawn.lua` falls back to the rough mapping by garage type.
     */
    val nativeTypes = listOf("automobile", "bike", "boat", "heli", "plane", "submarine", "trailer", "train")

    /**
     * Look of a new fleet vehicle, the same as `VehicleLook.complete` in `te_bridge/imports/vehiclelook.lua` gives one
     * (a Lua test compares both): without stored colours the game rolls new ones every time the vehicle is created,
     * so the preview and every take-out would show another car. Extras and livery stay out: only a client knows them.
     */
    internal val fleetLookJson = "\"color1\":111,\"color2\":111,\"pearlescentColor\":111,\"wheelColor\":156,\"plateIndex\":0"

    /**
     * Names of the vehicle table on the main server. [model] = a plain column with the spawn name besides `model_name`
     * (QBCore/Qbox `vehicle`); `null` on ESX, where the model sits in the props JSON.
     */
    internal data class FleetTable(
        val table: SqlIdentifier,
        val props: SqlIdentifier,
        val stored: SqlIdentifier,
        val model: SqlIdentifier?,
    )

    data class FleetVehicle(
        val plate: String,
        val owner: String,
        val jobName: String,
        val garageId: String?,
        val vehicleType: String,
        val stored: Int,
        val nickname: String?,
        val minGrade: Int,
        val modelName: String?,
    ) {
        /** `stored` as text (key, argument `stored`) — the number alone tells nobody anything. */
        val statusKey: String
            get() = when (stored) {
                1 -> "garages.fleet.status.stored"
                0 -> "garages.fleet.status.out"
                2 -> "garages.fleet.status.impounded"
                else -> "garages.fleet.status.unknown"
            }

        /**
         * Colour token of the badge. Here instead of a nested ternary in the template: `th:style` with two nested
         * conditions only breaks when rendering, and templates are not compiled.
         */
        val statusColor: String
            get() = when (stored) {
                1 -> "var(--accent-green)"
                2 -> "var(--danger)"
                else -> "var(--accent-orange)"
            }

        /** Only parked vehicles may be moved or deleted. */
        val editable: Boolean get() = stored == 1
    }

    data class FleetJobSummary(val jobName: String, val total: Int, val stored: Int, val out: Int, val impounded: Int)

    /** `job:police` — owner of a fleet vehicle (`Garage.FleetOwner`). */
    fun fleetOwner(jobName: String) = "job:$jobName"

    /**
     * Is te_garage set up on **this** server?
     *
     * `min_grade` (and on QBCore/Qbox `owner`) is only added by te_garage (`server/schema.lua`, `sql/install.sql`).
     * Without it the server runs another garage script, and a faction fleet in the sense of te_garage does not exist.
     *
     * > ⚠️ The page has to say so **explicitly**. Without this check every query would fail with "Unknown column",
     * > `onQueryPrepared` would return `null` and the page would claim "game database not reachable" — a wrong
     * > statement that sends the search to the wrong end.
     */
    fun fleetSupported(): Boolean = fleetSupported(names())

    private fun fleetSupported(n: FleetTable): Boolean = hasColumn(n, "min_grade") && hasColumn(n, "owner")

    // ── Read ─────────────────────────────────────────────────────────

    /**
     * Fleet vehicles, optionally filtered. **`null` = game database not reachable** — deliberately not swallowed into
     * `emptyList()`, otherwise "database gone" would look like "the faction has no vehicles".
     */
    fun listFleet(jobName: String? = null, garageId: String? = null): List<FleetVehicle>? {
        val n = names()
        // Without te_garage's columns: an empty list instead of an error. The garage delete check uses this query
        // as well, and on a server without a fleet it shall simply find no vehicles.
        if (!fleetSupported(n)) return emptyList()
        val where = mutableListOf("owner LIKE 'job:%'")
        val params = mutableListOf<Any?>()
        jobName?.takeIf { it.isNotBlank() }?.let { where += "owner = ?"; params += fleetOwner(it) }
        garageId?.takeIf { it.isNotBlank() }?.let { where += "garage_id = ?"; params += it }

        val sql = """
            SELECT ${selectColumns(n)}
            FROM ${n.table.quoted}
            WHERE ${where.joinToString(" AND ")}
            ORDER BY owner, garage_id, plate
        """.trimIndent()

        return mysql.onQueryPrepared(sql, *params.toTypedArray()) { rs ->
            val out = mutableListOf<FleetVehicle>()
            while (rs.next()) out += readFleetRow(rs)
            out
        }
    }

    /** Vehicle counts per faction — one query for the whole overview, not one per job. */
    fun fleetSummary(): List<FleetJobSummary>? {
        val n = names()
        if (!fleetSupported(n)) return emptyList()
        val stored = n.stored.quoted
        val sql = """
            SELECT owner,
                   COUNT(*)            AS total,
                   SUM($stored = 1)    AS stored_count,
                   SUM($stored = 0)    AS out_count,
                   SUM($stored = 2)    AS impound_count
            FROM ${n.table.quoted}
            WHERE owner LIKE 'job:%'
            GROUP BY owner
            ORDER BY owner
        """.trimIndent()
        return mysql.onQueryPrepared(sql) { rs ->
            val out = mutableListOf<FleetJobSummary>()
            while (rs.next()) {
                val job = jobFromOwner(rs.getString("owner"))
                if (job != null) {
                    out += FleetJobSummary(
                        jobName = job,
                        total = rs.getInt("total"),
                        stored = rs.getInt("stored_count"),
                        out = rs.getInt("out_count"),
                        impounded = rs.getInt("impound_count"),
                    )
                }
            }
            out
        }
    }

    // ── Write ────────────────────────────────────────────────────────

    data class FleetResult(val ok: Boolean, val message: UiMessage)

    /**
     * Creates [count] vehicles for [jobName] in [garage].
     *
     * The spawn name goes into the props as **plain text** (`{"model":"police3", …}`), not as a joaat hash like in
     * `fleet.lua`: every reader normalises it anyway (`if type(model) == 'string' then model = joaat(model) end` in
     * `spawn.lua`), and a plain name stays readable in the database.
     */
    fun addVehicles(
        garage: GarageDefinition,
        jobName: String,
        model: String,
        nativeType: String?,
        count: Int,
        minGrade: Int,
        platePrefix: String?,
        nickname: String?,
    ): FleetResult {
        if (garage.kind != GarageKind.JOB) return FleetResult(false, UiMessage("garages.reject.not-job", garage.label))
        val n = names()
        if (!fleetSupported(n)) return FleetResult(false, NOT_SET_UP)
        val cleanModel = sanitizeModel(model)
            ?: return FleetResult(false, UiMessage("garages.fleet.result.model-invalid"))
        val maxAdd = garageConfig.fleetMaxPerAdd
        if (count < 1 || count > maxAdd) return FleetResult(false, UiMessage("garages.fleet.result.count", maxAdd))

        val cleanNickname = sanitizeNickname(nickname)
        val prefix = sanitizePrefix(platePrefix)
        val grade = minGrade.coerceIn(0, 100)
        val type = if (nativeType in nativeTypes) nativeType else null

        val plates = reservePlates(n, prefix, count)
            ?: return FleetResult(false, UiMessage("garages.fleet.result.no-plates"))

        val owner = fleetOwner(jobName)
        // Columns besides the fixed ones, the same for every row: te_garage's `model_name` where it exists, and the
        // spawn name and hash columns of QBCore/Qbox (`vehicle`, `hash`), like VehicleDb.insertValues in Lua.
        val extra = linkedMapOf<String, Any?>()
        if (hasColumn(n, "model_name")) extra["`model_name`"] = cleanModel
        n.model?.takeIf { it.name != "model_name" }?.let { extra[it.quoted] = cleanModel }
        // Signed like GetHashKey in Lua and the QBCore vehicle shop.
        if (hasColumn(n, "hash")) extra["`hash`"] = VehicleModelHash.of(cleanModel).toInt().toString()

        val cols = "owner, plate, ${n.props.quoted}, type, ${n.stored.quoted}, garage_id, fuel, engine, body, nickname, min_grade" +
            extra.keys.joinToString("") { ", $it" }
        val vals = "?, ?, ?, ?, 1, ?, 100, 1000.0, 1000.0, ?, ?" + extra.keys.joinToString("") { ", ?" }

        // One transaction: either all vehicles are created or none. A half created fleet with reserved but
        // missing plates would be hard to clean up by hand.
        val inserted = mysql.inTransaction { conn ->
            for (plate in plates) {
                val props = buildString {
                    append("{\"model\":\"").append(cleanModel).append("\",\"plate\":\"").append(plate).append("\"")
                    if (type != null) append(",\"vehicleType\":\"").append(type).append("\"")
                    append(",").append(fleetLookJson)
                    append("}")
                }
                val params = mutableListOf<Any?>(
                    owner, plate, props, garage.vehicleType.luaValue, garage.garageKey, cleanNickname, grade,
                )
                params.addAll(extra.values)
                mysql.updateOn(conn, "INSERT INTO ${n.table.quoted} ($cols) VALUES ($vals)", *params.toTypedArray())
            }
            plates.size
        } ?: return FleetResult(false, UiMessage("garages.fleet.result.add-failed"))

        logger.info(
            "Fleet: {}x '{}' created for {} in {} ({})",
            inserted, cleanModel, jobName, garage.garageKey, plates.joinToString(", "),
        )
        return FleetResult(
            true,
            UiMessage("garages.fleet.result.added", inserted, cleanModel, jobName, garage.label, plates.joinToString(", ")),
        )
    }

    /** Changes the minimum grade and/or the name. Works in every `stored` state. */
    fun updateVehicle(plate: String, minGrade: Int?, nickname: String?): FleetResult {
        val n = names()
        if (!fleetSupported(n)) return FleetResult(false, NOT_SET_UP)
        val row = findFleetVehicle(n, plate) ?: return FleetResult(false, UiMessage("garages.fleet.result.not-fleet", plate))
        val sets = mutableListOf<String>()
        val params = mutableListOf<Any?>()
        minGrade?.let { sets += "min_grade = ?"; params += it.coerceIn(0, 100) }
        // nickname == null means "leave it", the empty string means "remove the name".
        nickname?.let { sets += "nickname = ?"; params += sanitizeNickname(it) }
        if (sets.isEmpty()) return FleetResult(false, UiMessage("garages.fleet.result.nothing"))
        params += row.plate

        val affected = mysql.onUpdatePreparedCount(
            "UPDATE ${n.table.quoted} SET ${sets.joinToString(", ")} WHERE plate = ?", *params.toTypedArray(),
        )
        return if (affected > 0) FleetResult(true, UiMessage("garages.fleet.result.updated", row.plate))
        else FleetResult(false, UiMessage("garages.fleet.result.update-failed"))
    }

    /**
     * Moves a vehicle to another faction garage, only while it is parked — a vehicle that is out stands in the world
     * and lands where the driver parks it anyway.
     */
    fun moveVehicle(plate: String, target: GarageDefinition, rejectReason: (String, String?) -> UiMessage?): FleetResult {
        val n = names()
        if (!fleetSupported(n)) return FleetResult(false, NOT_SET_UP)
        val row = findFleetVehicle(n, plate) ?: return FleetResult(false, UiMessage("garages.fleet.result.not-fleet", plate))
        // Type, kind and job check live in GarageService.rejectReason — the same rule as on the vehicle page.
        rejectReason(row.vehicleType, row.jobName)?.let { return FleetResult(false, it) }
        val affected = mysql.onUpdatePreparedCount(
            "UPDATE ${n.table.quoted} SET garage_id = ? WHERE plate = ? AND ${n.stored.quoted} = 1", target.garageKey, row.plate,
        )
        return if (affected > 0) FleetResult(true, UiMessage("garages.fleet.result.moved", row.plate, target.label))
        else FleetResult(false, UiMessage("garages.fleet.result.move-not-stored", row.plate, UiMessage(row.statusKey, row.stored)))
    }

    /**
     * Deletes a fleet vehicle for good. Only at `stored = 1`: at `0` an entity without a row would stay in the world,
     * at `2` an impound record without a vehicle.
     */
    fun removeVehicle(plate: String): FleetResult {
        val n = names()
        if (!fleetSupported(n)) return FleetResult(false, NOT_SET_UP)
        val row = findFleetVehicle(n, plate) ?: return FleetResult(false, UiMessage("garages.fleet.result.not-fleet", plate))
        if (row.stored == 2) return FleetResult(false, UiMessage("garages.fleet.result.delete-impounded", row.plate))
        if (row.stored != 1) return FleetResult(false, UiMessage("garages.fleet.result.delete-out", row.plate))

        val affected = mysql.onUpdatePreparedCount(
            "DELETE FROM ${n.table.quoted} WHERE plate = ? AND ${n.stored.quoted} = 1", row.plate,
        )
        return if (affected > 0) {
            logger.info("Fleet: {} ({}) deleted", LogRedaction.plate(row.plate), row.jobName)
            FleetResult(true, UiMessage("garages.fleet.result.deleted", row.plate, row.jobName))
        } else {
            FleetResult(false, UiMessage("garages.fleet.result.delete-failed"))
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────

    /** One row, but only when it really belongs to the fleet (`owner = 'job:…'`). */
    fun findFleetVehicle(plate: String): FleetVehicle? {
        val n = names()
        return if (fleetSupported(n)) findFleetVehicle(n, plate) else null
    }

    private fun findFleetVehicle(n: FleetTable, plate: String): FleetVehicle? {
        val clean = plate.trim()
        if (clean.isBlank()) return null
        return mysql.onQueryPrepared(
            "SELECT ${selectColumns(n)} FROM ${n.table.quoted} WHERE plate = ?",
            clean,
        ) { rs -> if (rs.next()) readFleetRow(rs) else null }?.takeIf { it.jobName.isNotBlank() }
    }

    private fun selectColumns(n: FleetTable): String {
        val model = n.model
        val modelCol = when {
            hasColumn(n, "model_name") -> "model_name"
            model != null -> "${model.quoted} AS model_name"
            else -> "NULL AS model_name"
        }
        return "plate, owner, garage_id, type, ${n.stored.quoted} AS stored, nickname, min_grade, $modelCol"
    }

    private fun readFleetRow(rs: ResultSet) = FleetVehicle(
        // MySQL pads a CHAR plate with spaces; untrimmed it matches no WHERE a user triggers from the page.
        plate = (rs.getString("plate") ?: "").trimEnd(),
        owner = rs.getString("owner") ?: "",
        jobName = jobFromOwner(rs.getString("owner")) ?: "",
        garageId = rs.getString("garage_id"),
        vehicleType = rs.getString("type") ?: "car",
        stored = rs.getInt("stored"),
        nickname = rs.getString("nickname"),
        minGrade = rs.getInt("min_grade"),
        modelName = rs.getString("model_name"),
    )

    /** `job:police` → `police`; private vehicles (`char1:…`, a citizen id) give null (`Garage.JobFromOwner`). */
    private fun jobFromOwner(owner: String?): String? =
        owner?.takeIf { it.startsWith("job:") }?.removePrefix("job:")?.takeIf { it.isNotBlank() }

    /** The vehicle table of the main server from the schema mapping; ESX names where it maps nothing. */
    internal fun names(): FleetTable {
        val schema = schemaService.forPrimary()
        // Only plain columns: a field mapped to a JSON path (ESX model in the props) is no column to write.
        fun column(field: GameField): SqlIdentifier? = schema.resolve(field)?.takeIf { it.json == null }?.column
        val props = column(VehicleEntity.props) ?: SqlIdentifier.of("vehicle")
        return FleetTable(
            table = schema.table(VehicleEntity) ?: SqlIdentifier.of("owned_vehicles"),
            props = props,
            stored = column(VehicleEntity.stored) ?: SqlIdentifier.of("stored"),
            model = column(VehicleEntity.model)?.takeIf { it != props },
        )
    }

    /**
     * Does the column exist? `model_name` is optional (te_garage writes it only where another script created it),
     * `min_grade`/`owner` show whether te_garage is set up (`Garage.HasColumn` does the same in Lua).
     */
    private fun hasColumn(n: FleetTable, column: String): Boolean = mysql.onQueryPrepared(
        "SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() " +
            "AND TABLE_NAME = ? AND COLUMN_NAME = ?",
        n.table.name, column,
    ) { rs -> rs.next() } ?: false

    private fun sanitizeModel(model: String?): String? {
        val clean = model?.lowercase()?.replace(Regex("\\s+"), "") ?: return null
        if (clean.isEmpty() || clean.length > 32) return null
        return clean.takeIf { it.matches(Regex("[a-z0-9_-]+")) }
    }

    private fun sanitizeNickname(nickname: String?): String? =
        nickname?.replace(Regex("\\p{Cntrl}"), "")?.trim()?.take(64)?.takeIf { it.isNotBlank() }

    private fun sanitizePrefix(prefix: String?): String? =
        prefix?.uppercase()?.replace(Regex("[^A-Z0-9]"), "")?.takeIf { it.isNotEmpty() }
            ?.take(garageConfig.fleetPlatePrefixMaxLen)

    /**
     * [count] free plates, or null when that is not possible.
     *
     * **With a prefix** the numbers count up (LSPD001, LSPD002 …) so a fleet stays sorted and recognisable: ask once
     * for all plates of the prefix and fill the gaps. **Without a prefix** twice as many random candidates as needed,
     * and the database says in ONE query which are taken — a full table scan would be needlessly expensive.
     */
    private fun reservePlates(n: FleetTable, prefix: String?, count: Int): List<String>? {
        if (prefix != null) {
            val taken = mysql.onQueryPrepared(
                "SELECT plate FROM ${n.table.quoted} WHERE plate LIKE ?", "$prefix%",
            ) { rs ->
                val set = mutableSetOf<String>()
                while (rs.next()) set += (rs.getString("plate") ?: "").trimEnd()
                set
            } ?: return null

            // The prefix may not push the plate beyond 8 characters — the rest are the digits of the running number,
            // which also limit the fleet size per prefix.
            val digits = garageConfig.fleetPlateDigits.coerceIn(1, plateMaxLen - prefix.length)
            val maxNum = generateSequence(1) { it * 10 }.elementAt(digits) - 1
            val out = mutableListOf<String>()
            var i = 1
            while (out.size < count && i <= maxNum) {
                val plate = prefix + i.toString().padStart(digits, '0')
                if (plate !in taken) out += plate
                i++
            }
            return out.takeIf { it.size == count }
        }

        val candidates = LinkedHashSet<String>()
        while (candidates.size < count * 2) candidates += randomPlate()
        val placeholders = candidates.joinToString(",") { "?" }
        // Built as Array<Any?> on purpose: arrays are invariant in Kotlin, an Array<String> cannot be spread into
        // `vararg params: Any?`.
        val params = candidates.map<String, Any?> { it }.toTypedArray()
        val taken = mysql.onQueryPrepared(
            "SELECT plate FROM ${n.table.quoted} WHERE plate IN ($placeholders)", *params,
        ) { rs ->
            val set = mutableSetOf<String>()
            while (rs.next()) set += (rs.getString("plate") ?: "").trimEnd()
            set
        } ?: return null
        return candidates.filter { it !in taken }.take(count).takeIf { it.size == count }
    }

    private fun randomPlate(): String =
        (1..plateMaxLen).map { ('A' + random.nextInt(26)) }.joinToString("")
}
