package de.topicelite.admin_panel.services.livemap

data class MapLocation(
    val name: String,
    val worldX: Double,
    val worldY: Double,
)

/** Named places of the live map, from the setting `livemap.locations` (`Name|X|Y`, comma-separated). */
object MapLocations {
    private const val NAME_MAX_LENGTH = 60
    private const val WORLD_LIMIT = 20_000.0

    /** `PD|461.2|-1006.8` → [MapLocation]; `null` when the entry is malformed. */
    fun parse(entry: String): MapLocation? {
        val parts = entry.split('|').map { it.trim() }
        if (parts.size != 3) return null
        val (name, x, y) = parts
        if (name.isEmpty() || name.length > NAME_MAX_LENGTH) return null
        val worldX = x.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) <= WORLD_LIMIT } ?: return null
        val worldY = y.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) <= WORLD_LIMIT } ?: return null
        return MapLocation(name, worldX, worldY)
    }

    fun parseAll(entries: List<String>): List<MapLocation> = entries.mapNotNull(::parse)
}
