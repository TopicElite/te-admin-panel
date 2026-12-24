package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.settings.HouseRuleSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Service

/**
 * The FiveM group with every IC right (setting [HouseRuleSettings.ALL_RIGHTS_GROUP]): its members pass every right
 * check of te_staff, also without duty, and may ban and warn from the IC menu. Empty setting = nobody.
 * te_staff learns it per session through the rank answer (`allRights`).
 */
@Service
class AllRightsGroupService(
    private val settings: SettingsService,
    private val userFivemGroupService: UserFivemGroupService,
) {
    /** Is the user a member of the all-rights group (any of their FiveM groups that apply on [server])? */
    fun holds(user: User, server: GameServer? = null): Boolean =
        matches(settings.get(HouseRuleSettings.ALL_RIGHTS_GROUP), userFivemGroupService.getGroupNamesForUser(user, server))

    companion object {
        /** true when [group] is set and one of [groups] has exactly that name. */
        fun matches(group: String, groups: List<String>): Boolean {
            val name = group.trim()
            return name.isNotEmpty() && name in groups
        }
    }
}
