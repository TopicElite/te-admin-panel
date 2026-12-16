package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.modules.PanelPermission

/**
 * Who may grant which right: the checks the rights pages of team members and tool groups share
 * (`WebUserPermissionController`, `ToolPermissionGroupController`, `FivemRightsEdits`).
 */
object RightGrantRules {

    /**
     * Rights only an administrator grants or takes away — directly, through the content of a tool group or
     * through assigning it. They come from the register ([PanelPermission.adminOnly]); `webuser/view.html`
     * reads the same flag.
     */
    val adminOnlyPermissions: List<PanelPermission> get() = ModuleRegistry.adminOnlyPermissions

    /** true if the group grants at least one of the [adminOnlyPermissions]. */
    fun grantsAdminOnly(group: ToolPermissionGroup?): Boolean {
        if (group == null) return false
        val granted = WebUserPermissions().also { group.applyTo(it) }
        return adminOnlyPermissions.any { it.get(granted) }
    }

    /**
     * true if the charIdentifier (`char<n>:<hash>`) belongs to one of these licenses (`license:<hash>`).
     * The server resolves character rights from the charIdentifier alone (`/api/internal/admin/char-config`,
     * `resolve-group`), and it comes freely from the form — without this check a manager could grant himself
     * rights on his own character through someone else's page. Used through [FivemRightsEdits.isCharOf].
     */
    fun isCharOfLicenses(licenses: Set<String>, charIdentifier: String): Boolean =
        licenses.map { it.removePrefix("license:") }.any { it.isNotBlank() && charIdentifier.endsWith(":$it") }
}
