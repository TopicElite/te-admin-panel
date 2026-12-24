package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.entities.ServerScoped
import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.springframework.stereotype.Component
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.full.memberProperties
import de.topicelite.admin_panel.settings.AuditActor

/**
 * Writes every change of rights to `panel_audit_log` (kind [AuditKind.RIGHTS]): tool groups, IC groups and
 * FiveM groups (create, rename, delete, their rights), and the rights of a member (tool group, single panel
 * rights, IC group and IC rights, FiveM groups and ACEs, also per character). The admin right keeps its own
 * kind [AuditKind.ADMIN] (`AdminGrantService`).
 *
 * A change of rights is logged as two lists: in "before" the changed rights that were granted, in "after"
 * the changed rights that are granted now — a right only in "before" was revoked, one only in "after"
 * granted. Unchanged rights do not appear, and an edit that changes nothing writes no line. Values are the
 * technical keys (`canBan`), stable across languages. No secrets pass through here.
 *
 * Subjects:
 * `tool-group:<id>[:name|:rights|:scope]`, `ic-group:<id>[:name|:rights|:scope]`, `fivem-group:<name>[:aces|:parent|:default|:scope]`,
 * `member:<discordId>:<tool-group|rights|ic-group|ic-rights|fivem-groups|fivem-aces>` and per character
 * `member:<discordId>:char:<identifier>:<ic-group|ic-rights|fivem-groups|fivem-aces>`.
 */
@Component
class RightsAuditTrail(private val repository: PanelAuditEntryRepository) {

    // ─── Tool groups ───

    fun toolGroupCreated(group: ToolPermissionGroup, actor: WebUser) =
        record("$TOOL_GROUP${group.id}", null, group.name, actor(actor))

    fun toolGroupDeleted(group: ToolPermissionGroup, members: Int, actor: WebUser) =
        record("$TOOL_GROUP${group.id}", withMembers(group.name, members), null, actor(actor))

    /** [before] from [toolGroupRights], taken before the form was applied. */
    fun toolGroupSaved(group: ToolPermissionGroup, nameBefore: String, before: Set<String>, actor: WebUser) {
        if (nameBefore != group.name) record("$TOOL_GROUP${group.id}:name", nameBefore, group.name, actor(actor))
        rightsChanged("$TOOL_GROUP${group.id}:rights", before, toolGroupRights(group), actor(actor))
    }

    /** [before] from [scope], taken before the change; servers by id. */
    fun toolGroupScope(group: ToolPermissionGroup, before: String, actor: WebUser) =
        scopeChanged("$TOOL_GROUP${group.id}:scope", before, group, actor)

    // ─── IC groups ───

    fun icGroupCreated(group: IcPermissionGroup, actor: WebUser) =
        record("$IC_GROUP${group.id}", null, group.name, actor(actor))

    fun icGroupDeleted(group: IcPermissionGroup, members: Int, actor: WebUser) =
        record("$IC_GROUP${group.id}", withMembers(group.name, members), null, actor(actor))

    fun icGroupSaved(group: IcPermissionGroup, nameBefore: String, before: Set<String>, actor: WebUser) {
        if (nameBefore != group.name) record("$IC_GROUP${group.id}:name", nameBefore, group.name, actor(actor))
        rightsChanged("$IC_GROUP${group.id}:rights", before, icGroupRights(group), actor(actor))
    }

    fun icGroupScope(group: IcPermissionGroup, before: String, actor: WebUser) =
        scopeChanged("$IC_GROUP${group.id}:scope", before, group, actor)

    // ─── FiveM groups ───

    fun fivemGroupCreated(group: FivemAceGroup, actor: WebUser) =
        record("$FIVEM_GROUP${group.name}", null, group.displayName, actor(actor))

    fun fivemGroupDeleted(group: FivemAceGroup, members: Int, actor: WebUser) =
        record("$FIVEM_GROUP${group.name}", withMembers(group.displayName, members), null, actor(actor))

    /** Parent and default decide what a group inherits; the display name and sort order are no rights. */
    fun fivemGroupUpdated(name: String, parentBefore: String?, parentAfter: String?, defaultBefore: Boolean, defaultAfter: Boolean, actor: WebUser) {
        if (parentBefore != parentAfter) record("$FIVEM_GROUP$name:parent", parentBefore, parentAfter, actor(actor))
        if (defaultBefore != defaultAfter) record("$FIVEM_GROUP$name:default", defaultBefore.toString(), defaultAfter.toString(), actor(actor))
    }

    fun fivemGroupAceAdded(groupName: String, ace: String, value: String, actor: WebUser) =
        record("$FIVEM_GROUP$groupName:aces", null, ace(ace, value), actor(actor))

    fun fivemGroupAceRemoved(groupName: String, ace: String, value: String, actor: WebUser) =
        record("$FIVEM_GROUP$groupName:aces", ace(ace, value), null, actor(actor))

    // ─── A member ───

    fun memberToolGroup(target: WebUser, before: ToolPermissionGroup?, after: ToolPermissionGroup?, actor: String) {
        if (before?.id == after?.id) return
        record(member(target.user, "tool-group"), before?.name, after?.name, actor)
    }

    fun memberToolGroup(target: WebUser, before: ToolPermissionGroup?, after: ToolPermissionGroup?, actor: WebUser) =
        memberToolGroup(target, before, after, actor(actor))

    /** [before] from [memberRights], taken before the form was applied. */
    fun memberRights(target: WebUser, before: Set<String>, actor: WebUser) =
        rightsChanged(member(target.user, "rights"), before, memberRights(target.permissions), actor(actor))

    fun memberIcGroup(target: WebUser, before: IcPermissionGroup?, after: IcPermissionGroup?, actor: WebUser) {
        if (before?.id == after?.id) return
        record(member(target.user, "ic-group"), before?.name, after?.name, actor(actor))
    }

    fun memberIcRights(target: WebUser, before: Set<String>, actor: WebUser) =
        rightsChanged(member(target.user, "ic-rights"), before, icRights(target.icPermissions), actor(actor))

    fun memberFivemGroupAdded(user: User, groupName: String, actor: WebUser) =
        record(member(user, "fivem-groups"), null, groupName, actor(actor))

    fun memberFivemGroupRemoved(user: User, groupName: String, actor: WebUser) =
        record(member(user, "fivem-groups"), groupName, null, actor(actor))

    fun memberAceAdded(user: User, ace: String, value: String, actor: WebUser) =
        record(member(user, "fivem-aces"), null, ace(ace, value), actor(actor))

    fun memberAceRemoved(user: User, ace: String, value: String, actor: WebUser) =
        record(member(user, "fivem-aces"), ace(ace, value), null, actor(actor))

    // ─── A character of a member ───

    fun charIcGroup(user: User, charIdentifier: String, before: IcPermissionGroup?, after: IcPermissionGroup?, actor: WebUser) {
        if (before?.id == after?.id) return
        record(char(user, charIdentifier, "ic-group"), before?.name, after?.name, actor(actor))
    }

    fun charIcRights(user: User, charIdentifier: String, before: Set<String>, after: IcPermissions?, actor: WebUser) =
        rightsChanged(char(user, charIdentifier, "ic-rights"), before, icRights(after), actor(actor))

    fun charFivemGroupAdded(user: User, charIdentifier: String, groupName: String, actor: WebUser) =
        record(char(user, charIdentifier, "fivem-groups"), null, groupName, actor(actor))

    fun charFivemGroupRemoved(user: User, charIdentifier: String, groupName: String, actor: WebUser) =
        record(char(user, charIdentifier, "fivem-groups"), groupName, null, actor(actor))

    fun charAceAdded(user: User, charIdentifier: String, ace: String, value: String, actor: WebUser) =
        record(char(user, charIdentifier, "fivem-aces"), null, ace(ace, value), actor(actor))

    fun charAceRemoved(user: User, charIdentifier: String, ace: String, value: String, actor: WebUser) =
        record(char(user, charIdentifier, "fivem-aces"), ace(ace, value), null, actor(actor))

    fun fivemGroupScope(group: FivemAceGroup, before: String, actor: WebUser) =
        scopeChanged("$FIVEM_GROUP${group.name}:scope", before, group, actor)

    private fun scopeChanged(subject: String, before: String, group: ServerScoped, actor: WebUser) {
        val after = scope(group)
        if (before != after) record(subject, before, after, actor(actor))
    }

    private fun rightsChanged(subject: String, before: Set<String>, after: Set<String>, actor: String) {
        val changed = (before - after) + (after - before)
        if (changed.isEmpty()) return
        record(subject, list(before intersect changed), list(after intersect changed), actor)
    }

    private fun record(subject: String, old: String?, new: String?, actor: String) {
        repository.save(PanelAuditEntry(kind = AuditKind.RIGHTS, subject = subject.take(128), oldValue = old, newValue = new, changedBy = actor))
    }

    companion object {
        private const val TOOL_GROUP = "tool-group:"
        private const val IC_GROUP = "ic-group:"
        private const val FIVEM_GROUP = "fivem-group:"

        /** Who changed it, in the form of the other audit lines: `name (discordId)`. */
        fun actor(webUser: WebUser): String = AuditActor.of(webUser)

        /** Actor of a change the login provider made (tool group from the group mappings). */
        fun provider(registrationId: String): String = "login provider $registrationId"

        /** Granted panel rights of a tool group, by key (every right of the register, also of modules that are off). */
        fun toolGroupRights(group: ToolPermissionGroup): Set<String> =
            ModuleRegistry.permissions.filter { it.getIn(group) }.mapTo(sortedSetOf()) { it.key }

        /** Granted single panel rights of a member, by key. */
        fun memberRights(permissions: WebUserPermissions): Set<String> =
            ModuleRegistry.permissions.filter { it.get(permissions) }.mapTo(sortedSetOf()) { it.key }

        /** `ALL`, `LIVE`, `TEST` or `SERVERS:<id>,<id>`. */
        fun scope(group: ServerScoped): String =
            if (group.serverScope == ServerScope.SERVERS) "SERVERS:" + group.scopeServerIds.sorted().joinToString(",") else group.serverScope.name

        /** Switched-on IC rights, `dutyExempt` included; `null` = none. */
        fun icRights(permissions: IcPermissions?): Set<String> =
            permissions?.let { p -> IcPermissionFlags.ALL.filter { it.get(p) }.mapTo(sortedSetOf()) { it.name } }.orEmpty()

        /** Switched-on flags of an IC group: its rights and `dutyRequired`. */
        fun icGroupRights(group: IcPermissionGroup): Set<String> =
            IC_GROUP_FLAGS.filter { it.get(group) }.mapTo(sortedSetOf()) { it.name }

        @Suppress("UNCHECKED_CAST")
        private val IC_GROUP_FLAGS: List<KMutableProperty1<IcPermissionGroup, Boolean>> =
            IcPermissionGroup::class.memberProperties
                .filter { it is KMutableProperty1<*, *> && it.returnType.classifier == Boolean::class }
                .map { it as KMutableProperty1<IcPermissionGroup, Boolean> }

        private fun list(keys: Set<String>): String? = keys.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(", ")

        private fun ace(ace: String, value: String) = "$ace $value"

        private fun withMembers(name: String, members: Int) = if (members == 0) name else "$name ($members)"

        private fun member(user: User, part: String) = "member:${user.discordIdLong}:$part"

        private fun char(user: User, charIdentifier: String, part: String) = "member:${user.discordIdLong}:char:$charIdentifier:$part"
    }
}
