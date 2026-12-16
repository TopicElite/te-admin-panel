package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.configs.GrafanaLokiProxyConnector
import de.topicelite.admin_panel.entities.GrafanaActionLog
import de.topicelite.admin_panel.entities.GrafanaLogGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.GrafanaActionType
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.GrafanaActionLogRepository
import de.topicelite.admin_panel.repositories.GrafanaLogGroupRepository
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.utils.ConfirmName
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.Base64

/**
 * Grafana groups: one organisation each with a filtered Loki datasource. The main org is never a group, and a group
 * has no admin role (an org admin could add an unfiltered datasource). Depth: `grafana.md` → „Grafana-Gruppen“.
 */
@Service
class GrafanaLogGroupService(
    private val config: GrafanaConfig,
    private val proxy: GrafanaLokiProxyConnector,
    private val client: GrafanaAdminClient,
    private val repository: GrafanaLogGroupRepository,
    private val toolGroupRepository: ToolPermissionGroupRepository,
    private val logRepository: GrafanaActionLogRepository,
    // Repository, not WebUserService: that one hangs on this service through GrafanaAccessService (cycle).
    webUserRepository: WebUserRepository,
) {
    private val logger = LoggerFactory.getLogger(GrafanaLogGroupService::class.java)
    private val random = SecureRandom()
    private val trail = GrafanaActionTrail(logRepository, "grafana-groups")
    private val sync = GrafanaGroupSync(client, config, webUserRepository, trail)

    companion object {
        val ROLES = listOf("Viewer", "Editor")
        val LOG_CATEGORIES = listOf(
            "player", "combat", "anticheat", "inventory", "admin", "economy", "crime", "jobs",
            "vehicle", "housing", "medical", "wildlife", "world", "system", "misc",
        )
        val LEVELS = listOf("debug", "info", "warn", "error")
        const val FOLDER_UID = "panel-group"
        const val FOLDER_TITLE = "Vom Panel verwaltet"
        const val DATASOURCE_NAME = "Loki (gefiltert)"
        private val NAME_PATTERN = Regex("^[\\p{L}\\p{N} ._&()-]{2,60}$")
        private val DASHBOARD_UID = Regex("^[A-Za-z0-9_-]{1,40}$")
        private const val MAX_RULE_VALUES = 100
        private const val KEY_BYTES = 32
        /** Grafana keeps organisation names to 190 characters; the dissolved name must still fit. */
        private const val ORG_NAME_MAX_LENGTH = 190
    }

    fun isConfigured(): Boolean = config.isConfigured()

    fun proxyEnabled(): Boolean = config.isConfigured() && proxy.activePort > 0

    /** Why the log filter is not listening, if a port is set but could not be opened. */
    fun proxyFailure(): String? = proxy.failure

    fun syncEnabled(): Boolean = config.accountLinkingEnabled()

    fun list(): List<GrafanaLogGroup> = repository.findByOrderByNameAsc()

    fun find(id: Long): GrafanaLogGroup? = repository.findById(id).orElse(null)

    /** For the tab "Grafana" of a team member: a group organisation has no admin role. */
    fun isGroupOrg(orgId: Long): Boolean = repository.findFirstByOrgId(orgId) != null

    fun labelChoices(group: GrafanaLogGroup?): GrafanaLabelChoices {
        fun merge(vararg lists: List<String>) = lists.flatMap { it }.filter { LokiRule.VALUE.matches(it) }.distinct().sortedBy { it.lowercase() }
        return GrafanaLabelChoices(
            jobs = merge(client.lokiLabelValues("job"), group?.jobList.orEmpty()),
            categories = merge(LOG_CATEGORIES, client.lokiLabelValues("category"), group?.categoryList.orEmpty()),
            resources = merge(client.lokiLabelValues("resource"), group?.resourceList.orEmpty()),
            levels = (LEVELS + group?.levelList.orEmpty()).distinct(),
        )
    }

    fun matchers(group: GrafanaLogGroup): String? = LokiRule.of(group).matchers()

    fun detail(group: GrafanaLogGroup): GrafanaGroupDetail {
        val log = group.id?.let { logRepository.findTop30ByLogGroupIdOrderByCreatedAtDescIdDesc(it) }.orEmpty()
        val orgId = group.orgId
        if (!config.isConfigured() || orgId == null) {
            return unreadableDetail(group, log, note = UiMessage("grafana-groups.datasource.no-org"), error = null)
        }
        return try {
            val datasources = client.datasources(orgId)
            val own = datasources.firstOrNull { it.uid == group.datasourceUid }
            val note = datasourceNote(group, own, datasources)
            GrafanaGroupDetail(
                group = group,
                matchers = matchers(group),
                datasourceOk = own != null && note == null,
                datasourceNote = note,
                members = client.orgUsers(orgId).filter { it.login != config.adminUser }.sortedBy { it.login.lowercase() },
                mainDashboards = client.dashboards(config.mainOrgId),
                groupDashboards = client.dashboards(orgId),
                log = log,
                error = null,
            )
        } catch (e: Exception) {
            logger.warn("Grafana group {} not readable: {}", group.id, e.message)
            unreadableDetail(group, log, note = null, error = UiMessage("grafana-groups.error.unreachable-detail", e.message ?: ""))
        }
    }

    /** A second datasource in a group organisation would bypass the filter, so the page warns about it. */
    private fun datasourceNote(group: GrafanaLogGroup, own: GrafanaDatasource?, all: List<GrafanaDatasource>): UiMessage? = when {
        own == null -> UiMessage("grafana-groups.datasource.missing")
        own.url != proxyUrl(group) -> UiMessage("grafana-groups.datasource.wrong-url", own.url)
        all.size > 1 -> UiMessage("grafana-groups.datasource.others", all.filter { it.uid != own.uid }.joinToString { it.name })
        else -> null
    }

    private fun unreadableDetail(group: GrafanaLogGroup, log: List<GrafanaActionLog>, note: UiMessage?, error: UiMessage?) =
        GrafanaGroupDetail(group, matchers(group), false, note, emptyList(), emptyList(), emptyList(), log, error)

    private fun requireReady() {
        if (!config.isConfigured()) throw GrafanaAccessException(UiMessage("grafana-groups.error.not-configured"))
        if (!proxyEnabled()) throw GrafanaAccessException(UiMessage("grafana-groups.error.no-proxy"))
    }

    private fun requireGroup(id: Long): GrafanaLogGroup {
        val group = find(id) ?: throw GrafanaAccessException(UiMessage("grafana-groups.error.unknown-group"))
        if (group.orgId == config.mainOrgId) throw GrafanaAccessException(UiMessage("grafana-groups.error.main-org"))
        return group
    }

    private fun requireOrgId(group: GrafanaLogGroup): Long =
        group.orgId ?: throw GrafanaAccessException(UiMessage("grafana-groups.error.no-org"))

    private fun write(group: GrafanaLogGroup, type: GrafanaActionType, detail: String, by: User) =
        trail.write(null, type, detail, by, logGroupId = group.id)

    private fun <T> guarded(group: GrafanaLogGroup, type: GrafanaActionType, detail: String, by: User, block: () -> T): T =
        trail.guarded(null, type, detail, by, logGroupId = group.id, block = block)

    private fun proxyUrl(group: GrafanaLogGroup) = "http://127.0.0.1:${proxy.activePort}/internal/loki/${group.id}"

    private fun newKey(): String {
        val bytes = ByteArray(KEY_BYTES).also { random.nextBytes(it) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** Creates or overwrites the datasource with a new key; the old key stops working. */
    private fun installDatasource(group: GrafanaLogGroup, orgId: Long) {
        val key = newKey()
        val existing = group.datasourceUid?.let { uid -> client.datasources(orgId).firstOrNull { it.uid == uid } }
        val uid = if (existing != null) {
            client.updateLokiDatasource(orgId, existing.uid, DATASOURCE_NAME, proxyUrl(group), GrafanaLokiProxyFilter.KEY_HEADER, key)
            existing.uid
        } else {
            client.createLokiDatasource(orgId, DATASOURCE_NAME, proxyUrl(group), GrafanaLokiProxyFilter.KEY_HEADER, key)
        }
        group.datasourceUid = uid
        group.tokenHash = GrafanaLokiProxyFilter.sha256(key)
        group.updatedAt = utcNow()
        repository.save(group)
    }

    fun create(name: String, by: User): GrafanaLogGroup {
        requireReady()
        val clean = name.trim().replace(Regex("\\s+"), " ")
        requireFreeName(clean)
        val group = repository.save(GrafanaLogGroup(name = clean))
        var orgId: Long? = null
        try {
            val created = client.createOrg(clean)
            orgId = created
            setUpOrg(group, created)
            write(group, GrafanaActionType.GROUP_CREATE, "Organisation $created „$clean“", by)
            return group
        } catch (e: Exception) {
            orgId?.takeIf { it != config.mainOrgId }?.let { id -> runCatching { client.deleteOrg(id) } }
            runCatching { repository.delete(group) }
            logger.warn("Grafana group '{}' not created: {}", clean, e.message)
            if (e is GrafanaAccessException) throw e
            throw GrafanaAccessException(UiMessage("grafana-groups.error.not-created", e.message ?: ""))
        }
    }

    private fun requireFreeName(name: String) {
        if (!NAME_PATTERN.matches(name)) throw GrafanaAccessException(UiMessage("grafana-groups.error.name"))
        if (repository.existsByNameIgnoreCase(name)) throw GrafanaAccessException(UiMessage("grafana-groups.error.exists", name))
        val orgs = try {
            client.listOrgs()
        } catch (e: Exception) {
            throw GrafanaAccessException(UiMessage("grafana-groups.error.unreachable"))
        }
        if (orgs.any { it.name.equals(name, ignoreCase = true) }) throw GrafanaAccessException(UiMessage("grafana-groups.error.org-exists", name))
    }

    private fun setUpOrg(group: GrafanaLogGroup, orgId: Long) {
        if (orgId == config.mainOrgId) throw GrafanaAccessException(UiMessage("grafana-groups.error.main-org-returned"))
        group.orgId = orgId
        repository.save(group)
        installDatasource(group, orgId)
        client.ensureFolder(orgId, FOLDER_UID, FOLDER_TITLE)
    }

    fun saveRules(id: Long, jobs: List<String>, categories: List<String>, resources: List<String>, levels: List<String>, by: User) {
        val group = requireGroup(id)
        val j = ruleValues(jobs)
        val c = ruleValues(categories)
        val r = ruleValues(resources)
        val l = ruleValues(levels)
        group.jobs = j.joinToString(",")
        group.categories = c.joinToString(",")
        group.resources = r.joinToString(",")
        group.levels = l.joinToString(",")
        group.updatedAt = utcNow()
        repository.save(group)
        write(group, GrafanaActionType.GROUP_RULES, matchers(group) ?: "kein Job freigegeben — sperrt alles", by)
    }

    private fun ruleValues(values: List<String>): List<String> {
        val list = values.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        list.firstOrNull { !LokiRule.VALUE.matches(it) }?.let {
            throw GrafanaAccessException(UiMessage("grafana-groups.error.invalid-value", it))
        }
        if (list.size > MAX_RULE_VALUES) throw GrafanaAccessException(UiMessage("grafana-groups.error.too-many-values"))
        return list
    }

    fun saveAssignment(id: Long, toolGroupIds: List<Long>, role: String, by: User) {
        val group = requireGroup(id)
        if (role !in ROLES) throw GrafanaAccessException(UiMessage("grafana-groups.error.role"))
        group.toolGroups = toolGroupRepository.findAllById(toolGroupIds).toMutableSet()
        group.memberRole = role
        group.updatedAt = utcNow()
        repository.save(group)
        write(group, GrafanaActionType.GROUP_ASSIGN,
            "Rolle $role, Tool-Gruppen: ${group.toolGroups.sortedBy { it.name }.joinToString { it.name }.ifBlank { "keine" }}", by)
    }

    fun repairDatasource(id: Long, by: User) {
        requireReady()
        val group = requireGroup(id)
        val orgId = requireOrgId(group)
        guarded(group, GrafanaActionType.GROUP_DATASOURCE, "Neuer Schlüssel, Ziel ${proxyUrl(group)}", by) {
            installDatasource(group, orgId)
        }
    }

    fun preview(id: Long): GrafanaSyncPreview {
        requireReady()
        if (!syncEnabled()) throw GrafanaAccessException(UiMessage("grafana-groups.error.sync-needs-linking"))
        val group = requireGroup(id)
        val orgId = requireOrgId(group)
        try {
            return sync.preview(group, orgId)
        } catch (e: GrafanaAccessException) {
            throw e
        } catch (e: Exception) {
            throw GrafanaAccessException(UiMessage("grafana-groups.error.unreachable-detail", e.message ?: ""))
        }
    }

    /**
     * Applies the sync, but only for the ticked accounts and only as far as a fresh preview still contains them
     * unchanged. Whatever changed between preview and click stays untouched.
     */
    fun applySync(id: Long, addIds: Set<Long>, roleIds: Set<Long>, removeIds: Set<Long>, by: User): UiMessage {
        val group = requireGroup(id)
        val orgId = requireOrgId(group)
        return sync.apply(group, orgId, preview(id), addIds, roleIds, removeIds, by)
    }

    fun transferDashboards(id: Long, uids: List<String>, by: User): UiMessage {
        requireReady()
        val group = requireGroup(id)
        val orgId = requireOrgId(group)
        val dsUid = group.datasourceUid ?: throw GrafanaAccessException(UiMessage("grafana-groups.error.no-datasource"))
        val wanted = uids.map { it.trim() }.filter { it.matches(DASHBOARD_UID) }.distinct()
        return guarded(group, GrafanaActionType.GROUP_DASHBOARDS, "${wanted.size} Dashboard(s): ${wanted.joinToString()}", by) {
            requireMainDashboards(wanted)
            val sourceDatasources = client.datasources(config.mainOrgId)
            client.ensureFolder(orgId, FOLDER_UID, FOLDER_TITLE)
            val dropped = copyDashboards(orgId, dsUid, wanted, sourceDatasources)
            val removed = removeStaleCopies(orgId, wanted)
            group.dashboardUids = wanted.joinToString(",")
            group.updatedAt = utcNow()
            repository.save(group)
            UiMessage(
                "grafana-groups.dashboards.done",
                wanted.size,
                if (removed > 0) UiMessage("grafana-groups.dashboards.removed", removed) else "",
                if (dropped > 0) UiMessage("grafana-groups.dashboards.dropped", dropped) else "",
            )
        }
    }

    private fun requireMainDashboards(uids: List<String>) {
        val main = client.dashboards(config.mainOrgId).associateBy { it.uid }
        val missing = uids.filter { it !in main }
        if (missing.isNotEmpty()) throw GrafanaAccessException(UiMessage("grafana-groups.error.dashboards-missing", missing.joinToString()))
    }

    /** @return number of panels left out because they need another datasource */
    private fun copyDashboards(orgId: Long, datasourceUid: String, uids: List<String>, sourceDatasources: List<GrafanaDatasource>): Int =
        uids.sumOf { uid ->
            val result = GrafanaDashboardCopier.copy(client.dashboard(config.mainOrgId, uid), datasourceUid, sourceDatasources)
            client.saveDashboard(orgId, result.dashboard, FOLDER_UID)
            result.droppedPanels
        }

    private fun removeStaleCopies(orgId: Long, wanted: List<String>): Int {
        val stale = client.dashboards(orgId, FOLDER_UID).filter { it.uid !in wanted }
        stale.forEach { client.deleteDashboard(orgId, it.uid) }
        return stale.size
    }

    /** Returns the message for the user; it says whether the organisation is gone or left behind empty. */
    fun delete(id: Long, confirmName: String?, by: User): UiMessage {
        requireReady()
        val group = requireGroup(id)
        if (!ConfirmName.matches(confirmName, group.name)) throw GrafanaAccessException(UiMessage("grafana-groups.error.confirm-mismatch", group.name))
        val orgId = group.orgId?.takeIf { it != config.mainOrgId }
        var result = UiMessage("grafana-groups.deleted")
        guarded(group, GrafanaActionType.GROUP_DELETE, "„${group.name}“, Organisation $orgId", by) {
            if (orgId != null && !deleteOrDissolveOrg(group, orgId)) {
                result = UiMessage("grafana-groups.deleted-dissolved", orgId.toString(), dissolvedName(group, orgId))
                write(group, GrafanaActionType.GROUP_DELETE, "Organisation $orgId nicht löschbar, geleert und umbenannt", by)
            }
            repository.delete(group)
        }
        return result
    }

    /**
     * Some Grafana versions refuse `DELETE /api/orgs/{id}` (unified storage, `grafana.md`). Then the organisation is
     * emptied, deleted once more and otherwise left behind renamed; without a datasource nobody sees logs there.
     * @return true when the organisation is gone
     */
    private fun deleteOrDissolveOrg(group: GrafanaLogGroup, orgId: Long): Boolean {
        try {
            client.deleteOrg(orgId)
            return true
        } catch (e: GrafanaApiException) {
            logger.warn("Organization {} cannot be deleted directly ({}), emptying it", orgId, e.message)
        }
        emptyOrg(orgId)
        return try {
            client.deleteOrg(orgId)
            true
        } catch (e: GrafanaApiException) {
            client.renameOrg(orgId, dissolvedName(group, orgId))
            false
        }
    }

    /** Members are only removed while they keep another organisation; server admins stay. */
    private fun emptyOrg(orgId: Long) {
        client.datasources(orgId).forEach { client.deleteDatasource(orgId, it.uid) }
        client.dashboards(orgId).forEach { client.deleteDashboard(orgId, it.uid) }
        client.folderUids(orgId).forEach { client.deleteFolder(orgId, it) }
        client.orgUsers(orgId)
            .filter { it.login != config.adminUser }
            .filter { m -> client.userById(m.userId)?.serverAdmin != true && client.userOrgs(m.userId).size > 1 }
            .forEach { client.removeFromOrg(orgId, it.userId) }
    }

    /** Name of an organisation Grafana refused to delete; written to Grafana, so not translated. */
    private fun dissolvedName(group: GrafanaLogGroup, orgId: Long) = "${group.name} (aufgelöst, Org $orgId)".take(ORG_NAME_MAX_LENGTH)

    /** Before a tool group is deleted: otherwise `grafana_log_group_tool_groups` holds on to the foreign key. */
    fun detachToolGroup(toolGroupId: Long) {
        repository.findAll()
            .filter { g -> g.toolGroups.removeIf { it.id == toolGroupId } }
            .forEach { repository.save(it) }
    }
}
