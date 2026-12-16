package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every kind of rights change writes one line of kind RIGHTS: who, what, before → after. */
class RightsAuditTrailTest {

    private val repository: PanelAuditEntryRepository = mock(PanelAuditEntryRepository::class.java)
    private val trail = RightsAuditTrail(repository)

    private val editor = WebUser(user = User(username = "Lead", discordIdLong = 100L))
    private val member = WebUser(user = User(username = "Mod", discordIdLong = 200L))

    private fun entries(): List<PanelAuditEntry> {
        val captor = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(repository, atLeast(1)).save(captor.capture())
        return captor.allValues
    }

    private fun line(entry: PanelAuditEntry) = listOf(entry.subject, entry.oldValue, entry.newValue)

    @Test
    fun `tool groups - create, rename with rights, delete`() {
        val group = ToolPermissionGroup(name = "Support", id = 5)
        trail.toolGroupCreated(group, editor)

        val before = RightsAuditTrail.toolGroupRights(group)
        group.name = "Moderation"
        group.canWarn = true
        group.canTempBan = true
        trail.toolGroupSaved(group, "Support", before, editor)

        val revoke = RightsAuditTrail.toolGroupRights(group)
        group.canTempBan = false
        group.canRevokeWarn = true
        trail.toolGroupSaved(group, "Moderation", revoke, editor)
        trail.toolGroupDeleted(group, 3, editor)

        assertEquals(
            listOf(
                listOf("tool-group:5", null, "Support"),
                listOf("tool-group:5:name", "Support", "Moderation"),
                listOf("tool-group:5:rights", null, "canTempBan, canWarn"),
                listOf("tool-group:5:rights", "canTempBan", "canRevokeWarn"),
                listOf("tool-group:5", "Moderation (3)", null),
            ),
            entries().map(::line),
        )
        assertTrue(entries().all { it.kind == AuditKind.RIGHTS && it.changedBy == "Lead (100)" })
    }

    @Test
    fun `saving without a change writes nothing`() {
        val group = ToolPermissionGroup(name = "Support", id = 5, canWarn = true)
        trail.toolGroupSaved(group, "Support", RightsAuditTrail.toolGroupRights(group), editor)
        trail.memberToolGroup(member, group, group, editor)
        verifyNoInteractions(repository)
    }

    @Test
    fun `IC groups - rights and duty requirement`() {
        val group = IcPermissionGroup(name = "Guide", id = 7)
        trail.icGroupCreated(group, editor)
        val before = RightsAuditTrail.icGroupRights(group)
        group.canRevive = true
        group.dutyRequired = true
        trail.icGroupSaved(group, "Guide", before, editor)
        trail.icGroupDeleted(group, 0, editor)

        assertEquals(
            listOf(
                listOf("ic-group:7", null, "Guide"),
                listOf("ic-group:7:rights", null, "canRevive, dutyRequired"),
                listOf("ic-group:7", "Guide", null),
            ),
            entries().map(::line),
        )
    }

    @Test
    fun `FiveM groups - create, inheritance, default, ACEs, delete`() {
        val group = FivemAceGroup(name = "mod", displayName = "Moderator", id = 3)
        trail.fivemGroupCreated(group, editor)
        trail.fivemGroupUpdated("mod", "user", "support", defaultBefore = false, defaultAfter = false, actor = editor)
        trail.fivemGroupUpdated("mod", "support", "support", defaultBefore = false, defaultAfter = true, actor = editor)
        trail.fivemGroupAceAdded("mod", "command.kick", "allow", editor)
        trail.fivemGroupAceRemoved("mod", "command.kick", "allow", editor)
        trail.fivemGroupDeleted(group, 2, editor)

        assertEquals(
            listOf(
                listOf("fivem-group:mod", null, "Moderator"),
                listOf("fivem-group:mod:parent", "user", "support"),
                listOf("fivem-group:mod:default", "false", "true"),
                listOf("fivem-group:mod:aces", null, "command.kick allow"),
                listOf("fivem-group:mod:aces", "command.kick allow", null),
                listOf("fivem-group:mod", "Moderator (2)", null),
            ),
            entries().map(::line),
        )
    }

    @Test
    fun `a member - tool group, single rights, IC group and IC rights, FiveM groups and ACEs`() {
        val support = ToolPermissionGroup(name = "Support", id = 5)
        trail.memberToolGroup(member, null, support, editor)

        val before = RightsAuditTrail.memberRights(member.permissions)
        member.permissions = WebUserPermissions(canWarn = true)
        trail.memberRights(member, before, editor)

        trail.memberIcGroup(member, null, IcPermissionGroup(name = "Guide", id = 7), editor)
        val icBefore = RightsAuditTrail.icRights(member.icPermissions)
        member.icPermissions = IcPermissions(canKick = true, dutyExempt = true)
        trail.memberIcRights(member, icBefore, editor)

        trail.memberFivemGroupAdded(member.user, "mod", editor)
        trail.memberFivemGroupRemoved(member.user, "mod", editor)
        trail.memberAceAdded(member.user, "command.tp", "deny", editor)
        trail.memberAceRemoved(member.user, "command.tp", "deny", editor)

        assertEquals(
            listOf(
                listOf("member:200:tool-group", null, "Support"),
                listOf("member:200:rights", null, "canWarn"),
                listOf("member:200:ic-group", null, "Guide"),
                listOf("member:200:ic-rights", null, "canKick, dutyExempt"),
                listOf("member:200:fivem-groups", null, "mod"),
                listOf("member:200:fivem-groups", "mod", null),
                listOf("member:200:fivem-aces", null, "command.tp deny"),
                listOf("member:200:fivem-aces", "command.tp deny", null),
            ),
            entries().map(::line),
        )
    }

    @Test
    fun `a character - IC group, IC rights, FiveM groups and ACEs`() {
        val char = "char1:abc"
        trail.charIcGroup(member.user, char, IcPermissionGroup(name = "Guide", id = 7), null, editor)
        trail.charIcRights(member.user, char, setOf("canHeal"), IcPermissions(canRevive = true), editor)
        trail.charFivemGroupAdded(member.user, char, "mod", editor)
        trail.charFivemGroupRemoved(member.user, char, "mod", editor)
        trail.charAceAdded(member.user, char, "command.car", "allow", editor)
        trail.charAceRemoved(member.user, char, "command.car", "allow", editor)

        assertEquals(
            listOf(
                listOf("member:200:char:char1:abc:ic-group", "Guide", null),
                listOf("member:200:char:char1:abc:ic-rights", "canHeal", "canRevive"),
                listOf("member:200:char:char1:abc:fivem-groups", null, "mod"),
                listOf("member:200:char:char1:abc:fivem-groups", "mod", null),
                listOf("member:200:char:char1:abc:fivem-aces", null, "command.car allow"),
                listOf("member:200:char:char1:abc:fivem-aces", "command.car allow", null),
            ),
            entries().map(::line),
        )
    }

    @Test
    fun `a tool group set by the login provider names the provider`() {
        trail.memberToolGroup(member, ToolPermissionGroup(name = "Support", id = 5), null, RightsAuditTrail.provider("keycloak"))
        val entry = entries().single()
        assertEquals("login provider keycloak", entry.changedBy)
        assertEquals(listOf("member:200:tool-group", "Support", null), line(entry))
    }
}
