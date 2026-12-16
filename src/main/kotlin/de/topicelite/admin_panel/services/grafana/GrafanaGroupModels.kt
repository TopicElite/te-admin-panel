package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.entities.GrafanaActionLog
import de.topicelite.admin_panel.entities.GrafanaLogGroup
import de.topicelite.admin_panel.i18n.UiMessage

data class GrafanaLabelChoices(
    val jobs: List<String>,
    val categories: List<String>,
    val resources: List<String>,
    val levels: List<String>,
)

data class GrafanaGroupDetail(
    val group: GrafanaLogGroup,
    val matchers: String?,
    val datasourceOk: Boolean,
    val datasourceNote: UiMessage?,
    val members: List<GrafanaOrgUser>,
    val mainDashboards: List<GrafanaDashboardRef>,
    val groupDashboards: List<GrafanaDashboardRef>,
    val log: List<GrafanaActionLog>,
    val error: UiMessage?,
)

data class GrafanaSyncEntry(
    val grafanaUserId: Long,
    val login: String,
    val name: String,
    val discordId: Long,
    val currentRole: String?,
    val targetRole: String?,
)

data class GrafanaSyncPreview(
    val add: List<GrafanaSyncEntry>,
    val role: List<GrafanaSyncEntry>,
    val remove: List<GrafanaSyncEntry>,
    /** Team members of the tool groups without a Grafana account; the panel never creates accounts by itself. */
    val withoutAccount: List<String>,
    /** Server admins and accounts the panel leaves alone (login and reason, for the page). */
    val skipped: List<UiMessage>,
) {
    val empty: Boolean get() = add.isEmpty() && role.isEmpty() && remove.isEmpty()
}
