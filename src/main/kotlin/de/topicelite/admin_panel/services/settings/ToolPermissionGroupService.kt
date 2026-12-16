package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.grafana.GrafanaLogGroupService
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService
import de.topicelite.admin_panel.sso.LoginProviderService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** A tool or IC group could not be created; [problem] is the text for the page. */
class PermissionGroupRejected(val problem: UiMessage) : IllegalArgumentException(problem.key)

@Service
@Transactional
class ToolPermissionGroupService(
    private val groupRepository: ToolPermissionGroupRepository,
    private val webUserRepository: WebUserRepository,
    private val quickLinkService: QuickLinkService,
    private val txAdminConfigService: TxAdminConfigService,
    private val grafanaLogGroupService: GrafanaLogGroupService,
    private val loginProviderService: LoginProviderService,
) {

    fun getAll(): List<ToolPermissionGroup> = groupRepository.findByOrderByNameAsc()

    fun getById(id: Long): ToolPermissionGroup? = groupRepository.findById(id).orElse(null)

    fun create(name: String, color: String): ToolPermissionGroup {
        if (name.isBlank()) throw PermissionGroupRejected(UiMessage("team.group.name-empty"))
        if (groupRepository.existsByName(name.trim())) throw PermissionGroupRejected(UiMessage("team.group.exists", name.trim()))
        return groupRepository.save(ToolPermissionGroup(name = name.trim(), color = color))
    }

    fun save(group: ToolPermissionGroup): ToolPermissionGroup = groupRepository.save(group)

    /** How many team members have the group; the delete dialog names it. */
    fun countMembers(id: Long): Long = webUserRepository.countByToolPermissionGroupId(id)

    /** Returns the number of members that lost the group. */
    fun delete(id: Long): Int {
        val affectedUsers = webUserRepository.findAllByToolPermissionGroupId(id)
        affectedUsers.forEach { user ->
            user.toolPermissionGroup = null
            webUserRepository.save(user)
        }
        quickLinkService.detachGroup(id)
        txAdminConfigService.detachGroup(id)
        grafanaLogGroupService.detachToolGroup(id)
        loginProviderService.detachToolGroup(id)
        groupRepository.deleteById(id)
        return affectedUsers.size
    }
}
