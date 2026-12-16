package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupMirrorService
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Ändert die FiveM-Rechte eines Users: Gruppen und ACEs, global und je Charakter. Gemeinsam für die
 * Akte (`/user/{discordId}/fivem/…`) und das Teammitglied (`/webuser/{id}/fivem/…`); die Rechte des
 * Bearbeiters prüft der jeweilige Controller vorher.
 *
 * Entfernen trifft nur Einträge des übergebenen Users — eine geratene Id aus dem Pfad löschte sonst
 * den Eintrag eines Fremden, während Refresh und Spiegel an den User der Seite gingen.
 *
 * Jede Änderung steht im Protokoll ([RightsAuditTrail]), mit dem Bearbeiter `by`.
 */
class FivemRightsEdits(
    private val userFivemGroupService: UserFivemGroupService,
    private val userAcePermissionService: UserAcePermissionService,
    private val charPermissionService: CharPermissionService,
    private val fivemGroupMirrorService: FivemGroupMirrorService,
    private val fiveMApiService: FiveMApiService,
    private val fiveMUserService: FiveMUserService,
    private val audit: RightsAuditTrail,
) {

    fun addGroup(user: User, groupId: Long, by: WebUser) {
        val assignment = userFivemGroupService.assignGroup(user, groupId, by)
        audit.memberFivemGroupAdded(user, assignment.fivemGroup.name, by)
        fiveMApiService.postIcRefresh(user.discordId, addGroup = assignment.fivemGroup.name)
        fivemGroupMirrorService.mirrorUser(user)
    }

    fun removeGroup(user: User, groupId: Long, by: WebUser) {
        val removedGroupName = userFivemGroupService.removeGroup(user, groupId)
        removedGroupName?.let { audit.memberFivemGroupRemoved(user, it, by) }
        fiveMApiService.postIcRefresh(user.discordId, removeGroup = removedGroupName)
        fivemGroupMirrorService.mirrorUser(user)
    }

    fun addAce(user: User, ace: String, value: String, comment: String?, by: WebUser) {
        val added = userAcePermissionService.addAce(user, ace, value, comment, by)
        audit.memberAceAdded(user, added.ace, added.value, by)
        fiveMApiService.postIcRefresh(user.discordId, addAce = "$ace|$value")
    }

    fun removeAce(user: User, aceId: Long, by: WebUser) {
        if (userAcePermissionService.getAcesForUser(user).none { it.id == aceId }) return
        val removedAce = userAcePermissionService.removeAce(aceId)
        removedAce?.let { audit.memberAceRemoved(user, it.ace, it.value, by) }
        fiveMApiService.postIcRefresh(user.discordId, removeAce = removedAce?.let { "${it.ace}|${it.value}" })
    }

    fun addCharGroup(user: User, charId: Int, charIdentifier: String, groupId: Long, by: WebUser) {
        requireCharOf(user, charIdentifier)
        val assignment = charPermissionService.assignFivemGroup(user, charId, charIdentifier, groupId, by)
        audit.charFivemGroupAdded(user, charIdentifier, assignment.fivemGroup.name, by)
        fivemGroupMirrorService.mirrorUser(user)
    }

    fun removeCharGroup(user: User, assignmentId: Long, by: WebUser) {
        val assignment = charPermissionService.getFivemGroupsForUser(user).firstOrNull { it.id == assignmentId } ?: return
        charPermissionService.removeFivemGroup(assignmentId)
        audit.charFivemGroupRemoved(user, assignment.charIdentifier, assignment.fivemGroup.name, by)
        fivemGroupMirrorService.mirrorUser(user)
    }

    fun addCharAce(user: User, charId: Int, charIdentifier: String, ace: String, value: String, comment: String?, by: WebUser) {
        requireCharOf(user, charIdentifier)
        val added = charPermissionService.addAcePermission(user, charId, charIdentifier, ace, value, comment, by)
        audit.charAceAdded(user, charIdentifier, added.ace, added.value, by)
    }

    fun removeCharAce(user: User, aceId: Long, by: WebUser) {
        val removed = charPermissionService.getAcePermissionsForUser(user).firstOrNull { it.id == aceId } ?: return
        charPermissionService.removeAcePermission(aceId)
        audit.charAceRemoved(user, removed.charIdentifier, removed.ace, removed.value, by)
    }

    /**
     * Gehört der `charIdentifier` aus dem Formular zu einer Lizenz des Users
     * ([RightGrantRules.isCharOfLicenses])? Lizenzen sind LAZY, deshalb über den Service.
     */
    fun isCharOf(user: User, charIdentifier: String): Boolean =
        RightGrantRules.isCharOfLicenses(
            user.fiveMUser?.id?.let { fiveMUserService.getLicenses1IdsByFiveMUserId(it) }.orEmpty(), charIdentifier)

    private fun requireCharOf(user: User, charIdentifier: String) =
        require(isCharOf(user, charIdentifier)) { "Charakter gehört nicht zu diesem Benutzer" }

    companion object {
        /** Fehlertext einer gescheiterten Änderung als Query-Wert für das Banner der Seite. */
        fun errorQueryValue(e: Exception): String = URLEncoder.encode(e.message ?: "Fehler", StandardCharsets.UTF_8)
    }
}
