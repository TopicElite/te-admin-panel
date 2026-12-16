package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Was im txAdmin-Protokoll (`tx_admin_action_log`) steht. Gespeichert als Text — Namen nie
 * umbenennen, sonst passt der Bestand nicht mehr. Anzeigename: `txadmin.action-type.<name>` ([labelKey]).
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
