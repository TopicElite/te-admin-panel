package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/** Actions in the Grafana log; name on screen: `team.grafana.action.<name>` (`i18n/team.properties`). */
enum class GrafanaActionType : Translatable {
    CREATE,
    ORG_ADD,
    ORG_ROLE,
    ORG_REMOVE,
    DISABLE,
    ENABLE,
    DELETE,
    AUTO_DISABLE,
    GROUP_CREATE,
    GROUP_RULES,
    GROUP_ASSIGN,
    GROUP_DASHBOARDS,
    GROUP_DATASOURCE,
    GROUP_SYNC_ADD,
    GROUP_SYNC_ROLE,
    GROUP_SYNC_REMOVE,
    GROUP_DELETE,
    ;

    override val labelKey: String get() = "team.grafana.action." + name.lowercase().replace('_', '-')
}
