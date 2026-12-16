package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameserver.GameServerKind

/**
 * What a person may do in txAdmin on servers of one kind. Rights are granted per [GameServerKind], not
 * per server: see `docs/servers.md`. The only place that maps the permission columns to a kind.
 */
data class TxAdminRights(
    val control: Boolean,
    val schedule: Boolean,
    val viewResources: Boolean,
    /** Never on live servers: there is no such right, `TxAdminService` refuses as well. */
    val manageResources: Boolean,
    val viewConsole: Boolean,
    val useConsole: Boolean,
    val viewLogs: Boolean,
    /** All config files of the server, not only those shared with the person. */
    val manageConfigs: Boolean,
) {
    /** Any right that needs a txAdmin connection. */
    val any: Boolean get() = control || schedule || viewResources || viewConsole || viewLogs

    companion object {
        fun of(permissions: WebUserPermissions, kind: GameServerKind): TxAdminRights = when (kind) {
            GameServerKind.TEST -> TxAdminRights(
                control = permissions.canControlTxAdminTest,
                schedule = permissions.canManageTxAdminScheduleTest,
                viewResources = permissions.canViewTxAdminResourcesTest || permissions.canManageTxAdminResourcesTest,
                manageResources = permissions.canManageTxAdminResourcesTest,
                viewConsole = permissions.canViewTxAdminConsoleTest || permissions.canUseTxAdminConsoleTest,
                useConsole = permissions.canUseTxAdminConsoleTest,
                viewLogs = permissions.canViewTxAdminLogsTest,
                manageConfigs = permissions.canManageTxAdminConfigsTest,
            )
            GameServerKind.LIVE -> TxAdminRights(
                control = permissions.canControlTxAdminLive,
                schedule = permissions.canManageTxAdminScheduleLive,
                viewResources = permissions.canViewTxAdminResourcesLive,
                manageResources = false,
                viewConsole = permissions.canViewTxAdminConsoleLive || permissions.canUseTxAdminConsoleLive,
                useConsole = permissions.canUseTxAdminConsoleLive,
                viewLogs = permissions.canViewTxAdminLogsLive,
                manageConfigs = permissions.canManageTxAdminConfigsLive,
            )
        }

        fun anyKind(permissions: WebUserPermissions): Boolean = GameServerKind.entries.any { of(permissions, it).any }
    }
}
