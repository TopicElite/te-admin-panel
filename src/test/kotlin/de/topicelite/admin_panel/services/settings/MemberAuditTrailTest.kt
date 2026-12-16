package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** Blocking and the team join date reach the log like rights do (P-002). */
class MemberAuditTrailTest {

    private val repository: PanelAuditEntryRepository = mock(PanelAuditEntryRepository::class.java)
    private val trail = MemberAuditTrail(repository)

    private val editor = WebUser(user = User(username = "Lead", discordIdLong = 100L))
    private val member = WebUser(user = User(username = "Mod", discordIdLong = 200L))

    private fun entries(): List<PanelAuditEntry> {
        val captor = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(repository, atLeast(1)).save(captor.capture())
        return captor.allValues
    }

    @Test
    fun `block and unblock`() {
        trail.blocked(member, before = false, after = true, actor = editor)
        trail.blocked(member, before = true, after = false, actor = editor)

        assertEquals(
            listOf(
                listOf("member:200:blocked", StoredText.yesNo(false), StoredText.yesNo(true), "Lead (100)"),
                listOf("member:200:blocked", StoredText.yesNo(true), StoredText.yesNo(false), "Lead (100)"),
            ),
            entries().map { listOf(it.subject, it.oldValue, it.newValue, it.changedBy) },
        )
        entries().forEach { assertEquals(AuditKind.TEAM, it.kind) }
    }

    @Test
    fun `automatic block names the panel as actor`() {
        trail.blockedForLostTeamRole(200L)
        assertEquals(StoredText.of(MemberAuditTrail.TEAM_ROLE_LOST), entries().single().changedBy)
    }

    @Test
    fun `team join date set and cleared`() {
        trail.teamJoinDate(member, null, LocalDate.of(2026, 12, 1), editor)
        trail.teamJoinDate(member, LocalDate.of(2026, 12, 1), null, editor)

        assertEquals(
            listOf(listOf("member:200:team-join-date", null, "2026-12-01"), listOf("member:200:team-join-date", "2026-12-01", null)),
            entries().map { listOf(it.subject, it.oldValue, it.newValue) },
        )
    }

    @Test
    fun `nothing changed, nothing written`() {
        trail.blocked(member, before = true, after = true, actor = editor)
        trail.teamJoinDate(member, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), editor)
        verifyNoInteractions(repository)
    }
}
