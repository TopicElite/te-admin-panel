package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.GrafanaActionLog
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.GrafanaActionType
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.GrafanaActionLogRepository
import de.topicelite.admin_panel.repositories.GrafanaLogGroupRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.Base64

data class GrafanaAccessView(
    val configured: Boolean,
    /** Why the account could not be read; text for the page (`@panelMessages.get`). */
    val error: UiMessage? = null,
    val user: GrafanaUser? = null,
    val memberships: List<GrafanaOrgMembership> = emptyList(),
    val orgs: List<GrafanaOrg> = emptyList(),
    val log: List<GrafanaActionLog> = emptyList(),
    val publicUrl: String = "",
    /** Organisationen der Grafana-Gruppen (`/admin/grafana-groups`): dort gibt es keine Admin-Rolle. */
    val groupOrgIds: List<Long> = emptyList(),
) {
    val freeOrgs: List<GrafanaOrg>
        get() = orgs.filter { o -> memberships.none { it.orgId == o.id } }
}

/**
 * A refused Grafana action. [problem] is the text for the page (team member tab and Grafana groups).
 */
class GrafanaAccessException(message: String, val problem: UiMessage? = null) : RuntimeException(message) {
    constructor(problem: UiMessage) : this(problem.toString(), problem)
}

@Service
class GrafanaAccessService(
    private val config: GrafanaConfig,
    private val client: GrafanaAdminClient,
    private val logRepository: GrafanaActionLogRepository,
    private val groupRepository: GrafanaLogGroupRepository,
) {
    private val logger = LoggerFactory.getLogger(GrafanaAccessService::class.java)
    private val random = SecureRandom()
    private val trail = GrafanaActionTrail(logRepository, "team.grafana")

    companion object {
        private const val ADMIN_ROLE = "Admin"
        val ROLES = listOf("Viewer", "Editor", ADMIN_ROLE)
        private const val LOGIN_MAX_LENGTH = 64
        private const val NAME_MAX_LENGTH = 100
        private const val PASSWORD_BYTES = 36
        private val LOGIN_PATTERN = Regex("^[A-Za-z0-9._-]{2,$LOGIN_MAX_LENGTH}$")
        /** Team prefix in front of the Discord name, e.g. "TE | Name". */
        private val TEAM_PREFIX = Regex("""^[^|]{1,10}\|\s*""")

        fun suggestLogin(discordTag: String, username: String): String {
            val tag = discordTag.substringBefore('#').trim()
            if (LOGIN_PATTERN.matches(tag)) return tag
            return username.replace(TEAM_PREFIX, "").lowercase()
                .replace(Regex("[^a-z0-9._-]+"), "-").trim('-', '.').take(LOGIN_MAX_LENGTH)
        }
    }

    /** The tab "Grafana" of a team member exists only while account linking is on. */
    fun isConfigured(): Boolean = config.accountLinkingEnabled()

    /** Link to the dashboard of the in-game team actions; empty while Grafana is off. */
    fun icActionsDashboardUrl(): String = if (config.isConfigured()) config.icActionsDashboardUrl else ""

    fun load(discordId: DiscordId): GrafanaAccessView {
        if (!isConfigured()) return GrafanaAccessView(configured = false)
        val log = logRepository.findTop20ByDiscordIdLongOrderByCreatedAtDescIdDesc(discordId.value)
        return try {
            val orgs = client.listOrgs()
            val user = client.findByDiscordId(discordId)
            val memberships = user?.let { client.userOrgs(it.id) }.orEmpty()
            GrafanaAccessView(true, null, user, memberships, orgs, log, config.publicUrl,
                groupRepository.findAll().mapNotNull { it.orgId })
        } catch (e: Exception) {
            logger.warn("Grafana not reachable: {}", e.message)
            GrafanaAccessView(true, UiMessage("team.grafana.error.unreachable-detail", e.message.orEmpty()), log = log, publicUrl = config.publicUrl)
        }
    }

    private fun requireConfigured() {
        if (!isConfigured()) throw GrafanaAccessException(UiMessage("team.grafana.error.not-configured"))
    }

    private fun requireRole(role: String) {
        if (role !in ROLES) throw GrafanaAccessException(UiMessage("team.grafana.error.unknown-role"))
    }

    /** An org admin could add an unfiltered datasource to a group organisation, so there it is Editor at most. */
    private fun requireRoleForOrg(orgId: Long, role: String) {
        requireRole(role)
        if (role == ADMIN_ROLE && groupRepository.findFirstByOrgId(orgId) != null) {
            throw GrafanaAccessException(UiMessage("team.grafana.error.group-org-role"))
        }
    }

    private fun requireOrg(orgId: Long): GrafanaOrg =
        client.listOrgs().firstOrNull { it.id == orgId } ?: throw GrafanaAccessException(UiMessage("team.grafana.error.no-org"))

    private fun requireManagedUser(discordId: DiscordId): GrafanaUser {
        val user = client.findByDiscordId(discordId) ?: throw GrafanaAccessException(UiMessage("team.grafana.error.no-account"))
        if (user.serverAdmin) throw GrafanaAccessException(UiMessage("team.grafana.error.server-admin"))
        return user
    }

    private fun randomPassword(): String {
        val bytes = ByteArray(PASSWORD_BYTES).also { random.nextBytes(it) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun create(discordId: DiscordId, login: String, name: String, orgId: Long, role: String, by: User) {
        requireConfigured()
        val cleanLogin = login.trim()
        val cleanName = name.trim()
        requireValidAccount(cleanLogin, cleanName)
        requireRoleForOrg(orgId, role)
        trail.guarded(discordId, GrafanaActionType.CREATE, "Login $cleanLogin, Organisation $orgId, Rolle $role", by) {
            val org = requireOrg(orgId)
            if (client.findByDiscordId(discordId) != null) throw GrafanaAccessException(UiMessage("team.grafana.error.exists"))
            if (client.findByLogin(cleanLogin) != null) throw GrafanaAccessException(UiMessage("team.grafana.error.login-taken", cleanLogin))
            val id = createLinkedUser(cleanLogin, cleanName, discordId, org.id)
            client.setOrgRole(org.id, id, role)
        }
    }

    private fun requireValidAccount(login: String, name: String) {
        if (!LOGIN_PATTERN.matches(login)) throw GrafanaAccessException(UiMessage("team.grafana.error.login"))
        if (name.isEmpty() || name.length > NAME_MAX_LENGTH) throw GrafanaAccessException(UiMessage("team.grafana.error.name"))
    }

    private fun createLinkedUser(login: String, name: String, discordId: DiscordId, orgId: Long): Long {
        val id = client.createUser(login, name, discordId, randomPassword(), orgId)
        try {
            client.link(id, discordId)
        } catch (e: Exception) {
            runCatching { client.delete(id) }
            throw e
        }
        return id
    }

    fun addOrg(discordId: DiscordId, orgId: Long, role: String, by: User) {
        requireConfigured()
        requireRoleForOrg(orgId, role)
        trail.guarded(discordId, GrafanaActionType.ORG_ADD, "Organisation $orgId, Rolle $role", by) {
            val user = requireManagedUser(discordId)
            val org = requireOrg(orgId)
            if (client.userOrgs(user.id).any { it.orgId == org.id }) throw GrafanaAccessException(UiMessage("team.grafana.error.already-member"))
            client.addToOrg(org.id, user.login, role)
        }
    }

    fun setRole(discordId: DiscordId, orgId: Long, role: String, by: User) {
        requireConfigured()
        requireRoleForOrg(orgId, role)
        trail.guarded(discordId, GrafanaActionType.ORG_ROLE, "Organisation $orgId, Rolle $role", by) {
            val user = requireManagedUser(discordId)
            if (client.userOrgs(user.id).none { it.orgId == orgId }) throw GrafanaAccessException(UiMessage("team.grafana.error.not-member"))
            client.setOrgRole(orgId, user.id, role)
        }
    }

    fun removeOrg(discordId: DiscordId, orgId: Long, by: User) {
        requireConfigured()
        trail.guarded(discordId, GrafanaActionType.ORG_REMOVE, "Organisation $orgId", by) {
            val user = requireManagedUser(discordId)
            val orgs = client.userOrgs(user.id)
            if (orgs.none { it.orgId == orgId }) throw GrafanaAccessException(UiMessage("team.grafana.error.not-member"))
            // Removing the last organisation makes Grafana delete the whole account.
            if (orgs.size <= 1) throw GrafanaAccessException(UiMessage("team.grafana.error.last-org"))
            client.removeFromOrg(orgId, user.id)
        }
    }

    fun setDisabled(discordId: DiscordId, disabled: Boolean, by: User) {
        requireConfigured()
        val type = if (disabled) GrafanaActionType.DISABLE else GrafanaActionType.ENABLE
        trail.guarded(discordId, type, "", by) {
            val user = requireManagedUser(discordId)
            if (disabled) client.disable(user.id) else client.enable(user.id)
        }
    }

    fun delete(discordId: DiscordId, by: User) {
        requireConfigured()
        trail.guarded(discordId, GrafanaActionType.DELETE, "", by) {
            val user = requireManagedUser(discordId)
            client.delete(user.id)
        }
    }

    fun disableForBlockedPanelUser(discordId: DiscordId, reason: String) {
        if (!isConfigured()) return
        Thread.ofVirtual().name("grafana-auto-disable").start {
            try {
                val user = client.findByDiscordId(discordId) ?: return@start
                if (user.serverAdmin || user.disabled) return@start
                client.disable(user.id)
                trail.write(discordId, GrafanaActionType.AUTO_DISABLE, reason, null)
            } catch (e: Exception) {
                logger.warn("Grafana access for {} not blocked: {}", discordId.value, e.message)
                trail.write(discordId, GrafanaActionType.AUTO_DISABLE, "$reason · Fehler: ${e.message}", null, success = false)
            }
        }
    }
}
