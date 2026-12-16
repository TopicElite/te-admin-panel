package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.modules.PanelPermissions
import de.topicelite.admin_panel.repositories.IcPermissionGroupRepository
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import org.springframework.stereotype.Component

/**
 * Readable names for the lines of [RightsAuditTrail], [MemberAuditTrail] and the admin right in the log
 * (Settings → Log): the member's name instead of the Discord ID, the group's name instead of its number and the
 * rights by their label instead of their key. What is stored stays the technical form (stable across languages
 * and renames); only the page translates. Gone members and groups keep their ID.
 */
@Component
class AuditLogLabels(
    private val users: UserRepository,
    private val toolGroups: ToolPermissionGroupRepository,
    private val icGroups: IcPermissionGroupRepository,
) {
    /** The names one page of the log needs, looked up at once. */
    fun names(entries: List<PanelAuditEntry>): AuditNames {
        val subjects = entries.filter { it.kind in NAMED_KINDS }.map { it.subject.split(':') }
        val memberIds = subjects.mapNotNull { parts ->
            when (parts[0]) {
                "member", "administrator" -> parts.getOrNull(1)?.toLongOrNull()
                else -> null
            }
        }.distinct()
        fun ids(area: String) = subjects.filter { it[0] == area }.mapNotNull { it.getOrNull(1)?.toLongOrNull() }.distinct()
        return AuditNames(
            members = if (memberIds.isEmpty()) emptyMap() else users.findByDiscordIdLongIn(memberIds).associate { it.discordIdLong to it.username },
            toolGroups = ids("tool-group").takeIf { it.isNotEmpty() }?.let { toolGroups.findAllById(it).associate { g -> g.id!! to g.name } }.orEmpty(),
            icGroups = ids("ic-group").takeIf { it.isNotEmpty() }?.let { icGroups.findAllById(it).associate { g -> g.id!! to g.name } }.orEmpty(),
        )
    }

    companion object {
        private val NAMED_KINDS = setOf(AuditKind.RIGHTS, AuditKind.ADMIN, AuditKind.TEAM)
        private val AREAS = setOf("tool-group", "ic-group", "fivem-group")

        /**
         * What a line of kind RIGHTS or TEAM is about: `<area>:<id>[:<part>]`, a member `member:<discordId>:<part>`,
         * a character `member:<discordId>:char:<identifier>:<part>` (the identifier may contain colons itself).
         * `null` = not of that form.
         */
        fun subject(subject: String, names: AuditNames): UiMessage? {
            val parts = subject.split(':')
            if (parts.size < 2) return null
            val (base, part) = when {
                parts[0] == "member" && parts.size >= 5 && parts[2] == "char" ->
                    UiMessage("settings.log.subject.rights.char", names.member(parts[1]), parts.subList(3, parts.size - 1).joinToString(":")) to parts.last()
                parts[0] == "member" && parts.size >= 3 -> UiMessage("settings.log.subject.rights.member", names.member(parts[1])) to parts[2]
                parts[0] in AREAS -> UiMessage("settings.log.subject.rights.${parts[0]}", names.group(parts[0], parts[1])) to parts.getOrNull(2)
                else -> return null
            }
            if (part == null) return base
            return UiMessage("settings.log.subject.rights.with-part", base, UiMessage("settings.log.rights.part.$part", fallback = part))
        }

        /** The admin right: `administrator:<discordId>`. */
        fun adminSubject(subject: String, names: AuditNames): UiMessage =
            UiMessage("settings.log.subject.admin", names.member(subject.substringAfter(':')))

        /**
         * A value of a rights line as labels: panel rights (`…:rights` of a member or tool group) and IC rights
         * (`…:ic-rights`, `ic-group:<id>:rights`) are lists of keys. `null` = the value is shown as it is stored.
         */
        fun rights(subject: String, value: String?): List<UiMessage>? {
            if (value.isNullOrBlank()) return null
            val parts = subject.split(':')
            val label: (String) -> UiMessage = when {
                parts.last() == "ic-rights" || (parts[0] == "ic-group" && parts.last() == "rights") -> ::icRight
                parts.last() == "rights" && parts[0] in setOf("member", "tool-group") -> ::panelRight
                else -> return null
            }
            return value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map(label)
        }

        /**
         * A panel right by its label. Rights whose label another right shares (txAdmin "Restart plan" for test and
         * live servers) get their group as well, otherwise the log would not say whether live rights were granted.
         */
        private fun panelRight(key: String): UiMessage {
            val permission = ModuleRegistry.permissions.firstOrNull { it.key == key } ?: return UiMessage(key, fallback = key)
            val group = permission.group
            val shared = ModuleRegistry.permissions.any { it !== permission && it.label == permission.label }
            return if (group == null || !shared) permission.labelMessage
            else UiMessage("settings.log.rights.in-group", permission.labelMessage, PanelPermissions.groupMessage(group))
        }

        private fun icRight(key: String): UiMessage =
            if (key == "dutyRequired") UiMessage("team.ic-group.duty-required", fallback = key)
            else UiMessage("team.ic.right.$key", fallback = key)
    }
}

/** Names for [AuditLogLabels]; an ID without a name stays the ID (member or group deleted since). */
class AuditNames(
    private val members: Map<Long, String> = emptyMap(),
    private val toolGroups: Map<Long, String> = emptyMap(),
    private val icGroups: Map<Long, String> = emptyMap(),
) {
    fun member(discordId: String): String = discordId.toLongOrNull()?.let(members::get) ?: discordId

    /** Tool and IC groups by number (`#5` when gone), FiveM groups by their name already. */
    fun group(area: String, id: String): String = when (area) {
        "tool-group" -> id.toLongOrNull()?.let(toolGroups::get) ?: "#$id"
        "ic-group" -> id.toLongOrNull()?.let(icGroups::get) ?: "#$id"
        else -> id
    }
}
