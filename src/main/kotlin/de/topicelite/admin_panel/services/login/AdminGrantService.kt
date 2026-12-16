package de.topicelite.admin_panel.services.login

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.springframework.stereotype.Service
import de.topicelite.admin_panel.settings.AuditActor

/**
 * Rules for owners and admins that the web user pages enforce (`docs/owner-and-permissions.md`):
 *
 * - Only owners grant or revoke the admin right ([setAdministrator]).
 * - Owners come from the properties: nobody blocks them, changes their rights or toggles their admin
 *   flag in the panel ([isProtected]).
 * - Every grant and revocation is written to the audit log.
 */
@Service
class AdminGrantService(
    private val webUserRepository: WebUserRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val sessionKillService: SessionKillService,
) {

    /** Returns the reason why the change is refused, `null` after a successful change. */
    fun setAdministrator(actor: WebUser, target: WebUser, granted: Boolean): UiMessage? {
        if (!actor.panelOwner) return UiMessage("team.user.admin.owner-only")
        if (isProtected(target)) return OWNER_HINT
        if (target.icOnly) return UiMessage("team.user.admin.ic-only")
        if (target.administratorGranted == granted) return null
        val targetId = target.id ?: return UiMessage("team.user.not-found")

        webUserRepository.updateAdministratorGranted(targetId, granted)
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.ADMIN,
                subject = "administrator:${target.user.discordIdLong}",
                oldValue = StoredText.yesNo(!granted),
                newValue = StoredText.yesNo(granted),
                changedBy = AuditActor.of(actor),
            )
        )
        // Without the team role the former admin has no access any more: end the open sessions now
        // instead of waiting for the next request.
        if (!granted && !target.webUserActive) DiscordId.orNull(target.user.discordIdLong)?.let { sessionKillService.killSessions(it) }
        return null
    }

    companion object {
        val OWNER_HINT = UiMessage("team.user.owner-hint")

        /** Owners cannot be blocked, deprived of rights or have their admin flag changed in the panel. */
        fun isProtected(target: WebUser): Boolean = target.panelOwner
    }
}
