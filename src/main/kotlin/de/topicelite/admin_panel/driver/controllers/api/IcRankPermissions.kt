package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.services.settings.IcPermissionFlags

/**
 * The IC rights te_staff gets with `/rank`, keyed the way the FiveM side reads them: `canHighTeamChat` →
 * `highteamchat` (without `can`, lower case). The same map as the character path
 * (`CharPermissionService.getCharConfig`), built in one place: [IcPermissionFlags.apiMap].
 */
object IcRankPermissions {

    fun of(ic: IcPermissions): Map<String, Boolean> = IcPermissionFlags.apiMap(ic)
}
