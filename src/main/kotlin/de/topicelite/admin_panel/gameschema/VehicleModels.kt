package de.topicelite.admin_panel.gameschema

import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

/**
 * Model hashes as GTA computes them (`GetHashKey`, Jenkins one-at-a-time over the lowercase name). Hashes compare as
 * unsigned 32-bit values: ESX stores them signed (`-1216765807`), other scripts unsigned (`3078201489`).
 */
object VehicleModelHash {
    private const val MASK = 0xFFFFFFFFL

    fun of(name: String): Long {
        var h = 0L
        for (b in name.lowercase().toByteArray(Charsets.UTF_8)) {
            h = (h + (b.toLong() and 0xFF)) and MASK
            h = (h + (h shl 10)) and MASK
            h = h xor (h ushr 6)
        }
        h = (h + (h shl 3)) and MASK
        h = h xor (h ushr 11)
        h = (h + (h shl 15)) and MASK
        return h
    }

    /** The hash in [value] as unsigned 32-bit number; `null` when [value] is no whole number in the 32-bit range. */
    fun parse(value: String): Long? {
        val n = value.trim().toLongOrNull() ?: return null
        return if (n in Int.MIN_VALUE.toLong()..MASK) n and MASK else null
    }
}

/**
 * The model of a vehicle as stored: [name] a spawn name (QBCore `vehicle`, a garage script's `model_name`) or a name
 * found for the hash; [hash] the stored number when no name was found for it (shown as "Hash …").
 */
data class VehicleModel(val name: String?, val hash: Long?) {
    companion object {
        /** [raw] as read; a number is looked up in [names] (unsigned hash → spawn name). */
        fun of(raw: String?, names: () -> Map<Long, String>): VehicleModel {
            val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return VehicleModel(null, null)
            val hash = VehicleModelHash.parse(value) ?: return VehicleModel(value, null)
            return names()[hash]?.let { VehicleModel(it, null) } ?: VehicleModel(null, value.toLong())
        }
    }
}

/** The queries for the entity `vehicleModel`, on any [GameSession]. */
object VehicleModelQueries {
    private const val M = "m"
    private const val LIMIT = 20_000

    /** Unsigned hash → spawn name of every model the mapping names; empty when `vehicleModel` is not mapped. */
    fun byHash(s: GameSession): Map<Long, String> {
        val table = s.schema.table(VehicleModelEntity) ?: return emptyMap()
        val model = s.schema.field(VehicleModelEntity.model, M) ?: return emptyMap()
        return s.sql.selectDistinct(model).from(GameSql.table(table, M)).limit(LIMIT).fetch()
            .mapNotNull { r -> r.value1()?.trim()?.takeIf(String::isNotEmpty) }
            .associateBy(VehicleModelHash::of)
    }
}

/**
 * The model names of the main server for a few minutes: a list page would otherwise read the whole vehicle list
 * on each request. Kept per mapping ([GameSchema] by identity), so a changed mapping or another main server
 * reads anew.
 */
class VehicleModelNames(private val ttl: Duration = Duration.ofMinutes(5), private val now: () -> Instant = Instant::now) {
    private class Entry(val schema: GameSchema, val at: Instant, val names: Map<Long, String>)

    private val cached = AtomicReference<Entry?>(null)

    fun of(s: GameSession): Map<Long, String> {
        cached.get()?.takeIf { it.schema === s.schema && it.at.plus(ttl).isAfter(now()) }?.let { return it.names }
        return VehicleModelQueries.byHash(s).also { cached.set(Entry(s.schema, now(), it)) }
    }
}
