package de.topicelite.admin_panel.services.plane

/** Die Plane-Aufrufe, die [PlaneDeploySyncService] braucht. Umgesetzt von [PlaneApiService]. */
interface PlaneDeployClient {
    fun findIssueByKey(key: String): PlaneApiService.IssueRef?
    fun getIssue(projectId: String, issueId: String): PlaneApiService.IssueRef?
    fun projectStates(projectId: String): List<PlaneApiService.StateEntry>
    fun setIssueState(projectId: String, issueId: String, stateId: String)
    fun addComment(projectId: String, issueId: String, commentHtml: String)
}
