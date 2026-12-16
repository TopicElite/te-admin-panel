package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.springframework.stereotype.Component
import java.time.LocalDate

/**
 * Writes changes to a team member's access and profile that are no rights to `panel_audit_log` (kind
 * [AuditKind.TEAM]): blocking and unblocking (also the automatic block when the team role is gone) and the
 * team join date. Rights stay with [RightsAuditTrail], the admin right with `AdminGrantService`.
 *
 * Subjects: `member:<discordId>:blocked` (values yes/no as tokens), `member:<discordId>:team-join-date`
 * (ISO date, empty = none). A change that changes nothing writes no line.
 */
@Component
class MemberAuditTrail(private val repository: PanelAuditEntryRepository) {

    fun blocked(target: WebUser, before: Boolean, after: Boolean, actor: WebUser) =
        blocked(target.user.discordIdLong, before, after, AuditActor.of(actor))

    /** The block the panel sets itself when a member loses the team role in Discord. */
    fun blockedForLostTeamRole(discordId: Long) = blocked(discordId, false, true, StoredText.of(TEAM_ROLE_LOST))

    fun teamJoinDate(target: WebUser, before: LocalDate?, after: LocalDate?, actor: WebUser) {
        if (before == after) return
        record(subject(target.user.discordIdLong, "team-join-date"), before?.toString(), after?.toString(), AuditActor.of(actor))
    }

    private fun blocked(discordId: Long, before: Boolean, after: Boolean, actor: String) {
        if (before == after) return
        record(subject(discordId, "blocked"), StoredText.yesNo(before), StoredText.yesNo(after), actor)
    }

    private fun record(subject: String, old: String?, new: String?, actor: String) {
        repository.save(PanelAuditEntry(kind = AuditKind.TEAM, subject = subject.take(128), oldValue = old, newValue = new, changedBy = actor))
    }

    companion object {
        /** Actor of the automatic block (message `stored.team.role-lost`). */
        const val TEAM_ROLE_LOST = "stored.team.role-lost"

        private fun subject(discordId: Long, part: String) = "member:$discordId:$part"
    }
}
