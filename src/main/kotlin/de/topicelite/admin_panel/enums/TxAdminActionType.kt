package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Entries of the txAdmin log (`tx_admin_action_log`). Stored as text: never rename, or existing rows
 * no longer match.
 */
enum class TxAdminActionType : Translatable {
    SERVER_START,
    SERVER_STOP,
    SERVER_RESTART,
    SCHEDULE_SKIP,
    SCHEDULE_UNSKIP,
    SCHEDULE_ONCE,
    RESOURCE_START,
    RESOURCE_STOP,
    RESOURCE_ENSURE,
    RESOURCE_RESTART,
    RESOURCE_REFRESH,
    CONSOLE_COMMAND,
    CONFIG_CREATE,
    CONFIG_SAVE,
    CONFIG_ROLLBACK,
    CONFIG_COPY,
    CONFIG_ACCESS;

    override val labelKey: String get() = "txadmin.action-type.${name.lowercase().replace('_', '-')}"
}
