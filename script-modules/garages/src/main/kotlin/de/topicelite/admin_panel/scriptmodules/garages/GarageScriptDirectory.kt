package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.services.fivem.GarageDirectory
import de.topicelite.admin_panel.services.fivem.GarageTarget
import de.topicelite.admin_panel.services.fivem.VehicleTableGarageDirectory
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ModuleService
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component

/**
 * [GarageDirectory] of the garage module: the garages from the panel's garage configuration with the rules
 * of the garage script ([GarageService.rejectReason]); fleet vehicles need the fleet right. While the module
 * `garages` is off, the core default answers ([VehicleTableGarageDirectory]).
 */
@Primary
@Component
class GarageScriptDirectory(
    private val garages: GarageService,
    private val modules: ModuleService,
    private val fallback: VehicleTableGarageDirectory,
    private val messages: PanelMessages,
) : GarageDirectory {

    private val active: Boolean get() = modules.isEnabled(MODULE)

    override fun all(): List<GarageTarget> = if (!active) fallback.all() else garages.all().map { it.toTarget() }

    override fun find(key: String): GarageTarget? = if (!active) fallback.find(key) else garages.byKey(key)?.toTarget()

    override fun rejectReason(target: GarageTarget, vehicleType: String, fleetJob: String?): String? {
        if (!active) return fallback.rejectReason(target, vehicleType, fleetJob)
        val garage = garages.byKey(target.key) ?: return null
        return garages.rejectReason(garage, vehicleType, fleetJob)?.let { messages.get(it) }
    }

    override fun mayMove(permissions: WebUserPermissions, fleetJob: String?): Boolean =
        if (fleetJob != null && modules.isEnabled(FLEET_MODULE)) permissions.has("canManageFleet") else fallback.mayMove(permissions, fleetJob)

    private fun GarageDefinition.toTarget() = GarageTarget(garageKey, label.ifBlank { garageKey }, messages.get(kind.labelKey))

    private companion object {
        const val MODULE = "garages"
        const val FLEET_MODULE = "fleet"
    }
}
