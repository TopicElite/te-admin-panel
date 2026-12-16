package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameschema.GameVehicleRepository
import org.springframework.stereotype.Component

/** A garage a vehicle can be stored in or moved to. [detail] is an optional hint for the choice (kind of garage). */
data class GarageTarget(val key: String, val label: String, val detail: String? = null) {
    val display: String get() = label + (detail?.let { " · $it" } ?: "") + " ($key)"
}

/**
 * The garages the core pages offer (vehicle detail: store, move; vehicle list: labels). Core interface, so the
 * vehicle pages work without a garage script: [VehicleTableGarageDirectory] offers the names already used in
 * the garage column, without rules. A script module with its own garages provides the full version as
 * `@Primary` bean (garage rules, fleet vehicles). Docs: `docs/modules.md` → "For developers".
 */
interface GarageDirectory {
    /** Every garage, sorted by key. */
    fun all(): List<GarageTarget>

    fun find(key: String): GarageTarget? = all().firstOrNull { it.key == key }

    /** Key → display name, for lists. */
    fun labels(): Map<String, String> = all().associate { it.key to it.label }

    /** Why [target] refuses a vehicle of [vehicleType] owned by [fleetJob] (`null` = private); `null` = accepted. */
    fun rejectReason(target: GarageTarget, vehicleType: String, fleetJob: String?): String? = null

    /** Whether the user may store or move a vehicle of [fleetJob] (`null` = private vehicle). */
    fun mayMove(permissions: WebUserPermissions, fleetJob: String?): Boolean = permissions.canStoreFiveMVehicle
}

/** Default without a garage script: the garage names the vehicle table already uses, no rules. */
@Component
class VehicleTableGarageDirectory(private val vehicles: GameVehicleRepository) : GarageDirectory {
    override fun all(): List<GarageTarget> =
        runCatching { vehicles.garageNames().orEmpty() }.getOrDefault(emptyList()).map { GarageTarget(it, it) }
}
