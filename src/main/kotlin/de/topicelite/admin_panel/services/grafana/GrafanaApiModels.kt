package de.topicelite.admin_panel.services.grafana

data class GrafanaOrg(val id: Long, val name: String)

data class GrafanaOrgMembership(val orgId: Long, val name: String, val role: String)

data class GrafanaUser(
    val id: Long,
    val login: String,
    val email: String,
    val name: String,
    val disabled: Boolean,
    val serverAdmin: Boolean,
    val lastSeenAge: String?,
)

data class GrafanaOrgUser(val userId: Long, val login: String, val name: String, val role: String)

data class GrafanaDashboardRef(val uid: String, val title: String, val folderUid: String, val folderTitle: String)

data class GrafanaDatasource(val uid: String, val name: String, val type: String, val url: String)

class GrafanaApiException(val status: Int, message: String) : RuntimeException(message)
