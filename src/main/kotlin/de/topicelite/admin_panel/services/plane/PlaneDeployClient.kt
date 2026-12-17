package de.topicelite.admin_panel.services.plane

/** The Plane calls [PlaneDeploySyncService] needs. Implemented by [PlaneApiService]. */
interface PlaneDeployClient {
    fun findIssueByKey(key: String): PlaneApiService.IssueRef?
    fun getIssue(projectId: String, issueId: String): PlaneApiService.IssueRef?
    fun projectStates(projectId: String): List<PlaneApiService.StateEntry>
    fun setIssueState(projectId: String, issueId: String, stateId: String)
    fun addComment(projectId: String, issueId: String, commentHtml: String)
}
