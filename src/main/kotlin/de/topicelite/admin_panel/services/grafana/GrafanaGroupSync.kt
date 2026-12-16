package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.GrafanaLogGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.GrafanaActionType
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.WebUserRepository

/** Member sync of one Grafana group; never creates accounts, never touches server admins or the panel account. */
class GrafanaGroupSync(
    private val client: GrafanaAdminClient,
    private val config: GrafanaConfig,
    private val webUserRepository: WebUserRepository,
    private val trail: GrafanaActionTrail,
) {
    fun preview(group: GrafanaLogGroup, orgId: Long): GrafanaSyncPreview {
        val allUsers = webUserRepository.findAll().toList()
        val withoutAccount = mutableListOf<String>()
        val skipped = mutableListOf<UiMessage>()
        val wanted = wantedMembers(group, allUsers, withoutAccount, skipped)
        val current = client.orgUsers(orgId).filter { it.login != config.adminUser }
        val add = wanted.values.filter { e -> current.none { it.userId == e.grafanaUserId } }
        val role = wanted.values.mapNotNull { e ->
            current.firstOrNull { it.userId == e.grafanaUserId }?.takeIf { it.role != e.targetRole }?.let { e.copy(currentRole = it.role) }
        }
        val remove = removals(current.filter { it.userId !in wanted.keys }, allUsers, skipped)
        return GrafanaSyncPreview(add, role, remove, withoutAccount, skipped)
    }

    fun apply(
        group: GrafanaLogGroup, orgId: Long, preview: GrafanaSyncPreview,
        addIds: Set<Long>, roleIds: Set<Long>, removeIds: Set<Long>, by: User,
    ): UiMessage {
        val tally = Tally()
        preview.add.filter { it.grafanaUserId in addIds }.forEach { e ->
            tally.record(group, e, GrafanaActionType.GROUP_SYNC_ADD, "${e.login} → Organisation $orgId (${group.name}), Rolle ${e.targetRole}", by) {
                client.addToOrg(orgId, e.login, e.targetRole ?: group.memberRole)
            }
        }
        preview.role.filter { it.grafanaUserId in roleIds }.forEach { e ->
            tally.record(group, e, GrafanaActionType.GROUP_SYNC_ROLE, "${e.login} in Organisation $orgId (${group.name}): ${e.currentRole} → ${e.targetRole}", by) {
                client.setOrgRole(orgId, e.grafanaUserId, e.targetRole ?: group.memberRole)
            }
        }
        preview.remove.filter { it.grafanaUserId in removeIds }.forEach { e ->
            tally.record(group, e, GrafanaActionType.GROUP_SYNC_REMOVE, "${e.login} aus Organisation $orgId (${group.name})", by) {
                client.removeFromOrg(orgId, e.grafanaUserId)
            }
        }
        return tally.message()
    }

    private fun wantedMembers(
        group: GrafanaLogGroup, allUsers: List<WebUser>,
        withoutAccount: MutableList<String>, skipped: MutableList<UiMessage>,
    ): LinkedHashMap<Long, GrafanaSyncEntry> {
        val wanted = linkedMapOf<Long, GrafanaSyncEntry>()
        targets(group, allUsers).forEach { w ->
            val gu = client.findByDiscordId(w.user.discordId)
            when {
                gu == null -> withoutAccount += w.user.username
                gu.serverAdmin -> skipped += UiMessage("grafana-groups.sync.skipped.server-admin", gu.login)
                else -> wanted.put(gu.id, GrafanaSyncEntry(gu.id, gu.login, w.user.username, w.user.discordIdLong, null, group.memberRole))
            }
        }
        return wanted
    }

    private fun targets(group: GrafanaLogGroup, allUsers: List<WebUser>): List<WebUser> {
        val groupIds = group.toolGroupIds.toSet()
        return allUsers
            .filter { w -> w.webUserActive && !w.blocked && w.user.discordIdLong > 0 && w.toolPermissionGroup?.id?.let { it in groupIds } == true }
            .sortedBy { it.user.username.lowercase() }
    }

    private fun removals(leaving: List<GrafanaOrgUser>, allUsers: List<WebUser>, skipped: MutableList<UiMessage>): List<GrafanaSyncEntry> {
        // The Discord ID of a removed member is only for the protocol; resolved once, and only when needed.
        val discordIdByGrafanaId by lazy { linkedDiscordIds(allUsers) }
        val remove = mutableListOf<GrafanaSyncEntry>()
        leaving.forEach { m ->
            val user = client.userById(m.userId)
            if (user == null || user.serverAdmin) {
                skipped += UiMessage("grafana-groups.sync.skipped.server-admin", m.login)
            } else if (client.userOrgs(m.userId).size <= 1) {
                // Removing the last organisation makes Grafana delete the whole account.
                skipped += UiMessage("grafana-groups.sync.skipped.last-org", m.login)
            } else {
                remove += GrafanaSyncEntry(m.userId, m.login, m.name, discordIdByGrafanaId[m.userId] ?: 0L, m.role, null)
            }
        }
        return remove
    }

    private fun linkedDiscordIds(allUsers: List<WebUser>): Map<Long, Long> =
        allUsers.mapNotNull { w -> DiscordId.orNull(w.user.discordIdLong) }.mapNotNull { id ->
            runCatching { client.linkedUserId(id) }.getOrNull()?.let { it to id.value }
        }.toMap()

    private inner class Tally {
        private var ok = 0
        private var failed = 0

        fun record(group: GrafanaLogGroup, e: GrafanaSyncEntry, type: GrafanaActionType, detail: String, by: User, action: () -> Unit) {
            try {
                action()
                trail.write(DiscordId.orNull(e.discordId), type, detail, by, logGroupId = group.id)
                ok++
            } catch (ex: Exception) {
                trail.write(DiscordId.orNull(e.discordId), type, "$detail · Fehler: ${ex.message}", by, success = false, logGroupId = group.id)
                failed++
            }
        }

        fun message(): UiMessage = when {
            ok == 0 && failed == 0 -> UiMessage("grafana-groups.sync.nothing")
            failed == 0 -> UiMessage("grafana-groups.sync.done", ok)
            else -> UiMessage("grafana-groups.sync.partial", ok, failed)
        }
    }
}
