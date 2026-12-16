package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.i18n.UiMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The log names members, groups and rights instead of showing Discord IDs and keys (NAM-021). */
class AuditLogLabelsTest {

    private val names = AuditNames(members = mapOf(200L to "Mod"), toolGroups = mapOf(5L to "Support"), icGroups = mapOf(7L to "Medic"))

    @Test
    fun `a member by name, a gone one by ID`() {
        assertEquals(
            UiMessage("settings.log.subject.rights.with-part", UiMessage("settings.log.subject.rights.member", "Mod"), UiMessage("settings.log.rights.part.rights")),
            AuditLogLabels.subject("member:200:rights", names),
        )
        assertEquals(UiMessage("settings.log.subject.rights.member", "999"), (AuditLogLabels.subject("member:999:tool-group", names)!!.args[0]))
        assertEquals(UiMessage("settings.log.subject.admin", "Mod"), AuditLogLabels.adminSubject("administrator:200", names))
    }

    @Test
    fun `a character keeps its identifier with colons`() {
        val label = AuditLogLabels.subject("member:200:char:char1:abc:ic-rights", names)!!
        assertEquals(UiMessage("settings.log.subject.rights.char", "Mod", "char1:abc"), label.args[0])
    }

    @Test
    fun `groups by name, a deleted one by number`() {
        assertEquals(UiMessage("settings.log.subject.rights.tool-group", "Support"), AuditLogLabels.subject("tool-group:5", names))
        assertEquals(UiMessage("settings.log.subject.rights.ic-group", "Medic"), AuditLogLabels.subject("ic-group:7", names))
        assertEquals(UiMessage("settings.log.subject.rights.tool-group", "#6"), AuditLogLabels.subject("tool-group:6", names))
        assertEquals(UiMessage("settings.log.subject.rights.fivem-group", "admin"), AuditLogLabels.subject("fivem-group:admin", names))
    }

    @Test
    fun `team lines of blocks and join dates`() {
        assertEquals(UiMessage("settings.log.rights.part.blocked"), AuditLogLabels.subject("member:200:blocked", names)!!.args[1])
        assertEquals(UiMessage("settings.log.rights.part.team-join-date"), AuditLogLabels.subject("member:200:team-join-date", names)!!.args[1])
    }

    @Test
    fun `rights by label`() {
        assertEquals(listOf("team.right.canBan", "team.right.canWarn"), AuditLogLabels.rights("member:200:rights", "canBan, canWarn")!!.map { it.key })
        assertEquals(listOf("team.right.canWarn"), AuditLogLabels.rights("tool-group:5:rights", "canWarn")!!.map { it.key })
        assertEquals(listOf("team.ic.right.canRevive"), AuditLogLabels.rights("member:200:char:char1:abc:ic-rights", "canRevive")!!.map { it.key })
        // Same label for test and live servers: the group tells them apart (R-NAM-004)
        val txAdmin = AuditLogLabels.rights("tool-group:5:rights", "canControlTxAdminLive, canControlTxAdminTest")!!
        assertEquals(listOf("settings.log.rights.in-group", "settings.log.rights.in-group"), txAdmin.map { it.key })
        assertEquals(listOf("team.right.group.live-server", "team.right.group.testserver"), txAdmin.map { (it.args[1] as UiMessage).key })
        assertEquals(listOf("team.ic.right.canKick", "team.ic-group.duty-required"), AuditLogLabels.rights("ic-group:7:rights", "canKick, dutyRequired")!!.map { it.key })
    }

    @Test
    fun `other values stay as stored`() {
        assertNull(AuditLogLabels.rights("member:200:tool-group", "Support"))
        assertNull(AuditLogLabels.rights("fivem-group:admin:aces", "command allow"))
        assertNull(AuditLogLabels.rights("member:200:rights", null))
    }
}
