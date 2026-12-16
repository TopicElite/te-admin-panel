package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.login.PanelOwners
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/**
 * Who besides the owners works in the panel: admins (granted by owners only) and team members
 * through the team role. Owner-only because granting the admin right is.
 */
@Component
class TeamStep(
    private val webUsers: WebUserRepository,
    private val bindings: DiscordBindingService,
    private val owners: PanelOwners,
) : SetupGuideStep {
    override val key = "team"
    override val order = 80
    override val docsLink = GuideDocs.link(key)
    override val ownerOnly = true
    override val fragment = "settings/guide-steps :: team"

    /**
     * Done with a granted admin or an active team member besides the owners. An owner who holds the team role is
     * active too, but alone they are not a team (NAM-003): with the role bound and nobody else, the step stays open.
     */
    override fun status(): StepStatus {
        val admins = admins().size
        val teamRoleBound = bindings.boundRoles()[RoleBindingPurpose.TEAM].orEmpty().isNotEmpty()
        val members = if (teamRoleBound) members() else 0
        return if (admins == 0 && members == 0L) StepStatus.open(UiMessage("guide.step.team.status.owners-only"))
        else StepStatus.done(UiMessage("guide.step.team.status.done", admins, members))
    }

    override fun addTo(model: Model) {
        model.addAttribute("owners", owners.configured().sorted())
        model.addAttribute("admins", admins())
    }

    /** Active, unblocked team members who are not owners. */
    private fun members(): Long {
        val ownerIds = owners.configured()
        return if (ownerIds.isEmpty()) webUsers.countByWebUserActiveTrueAndBlockedFalse()
        else webUsers.countByWebUserActiveTrueAndBlockedFalseAndUserDiscordIdLongNotIn(ownerIds)
    }

    /** Granted admins; an owner who also has the stored admin right does not count, as on the page. */
    private fun admins() = webUsers.findAllByAdministratorGrantedTrue().filter { !it.panelOwner }
}
