package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.settings.OperationsSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Limits of the player inventory that the panel needs when it writes **offline** into `users.inventory`
 * (bundle grants, `CharBundleService`).
 *
 * ⚠️ A **mirror** of the ox_inventory ConVars `inventory:slots` / `inventory:weight`: the panel never sees
 * the Lua side on the offline path. Change both together (settings tab "Operations"). A carry weight raised at
 * runtime (backpack etc.) is unknown here; the offline path checks against this base value.
 */
@Component
class FiveMInventoryConfig(private val settings: SettingsService) {

    val slots: Int get() = settings.get(OperationsSettings.INVENTORY_SLOTS)

    val maxWeight: Int get() = settings.get(OperationsSettings.INVENTORY_MAX_WEIGHT)
}
