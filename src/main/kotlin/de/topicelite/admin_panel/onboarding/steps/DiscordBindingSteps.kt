package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.discord.gateway.BindingPart
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingForm
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import de.topicelite.admin_panel.services.fivem.WhitelistGate
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/** Which Discord roles count as team, whitelist and so on. Needs the connected bot to offer the roles. */
@Component
class DiscordRolesStep(
    private val bindings: DiscordBindingService,
    private val bindingForm: DiscordBindingForm,
    private val whitelistGate: WhitelistGate,
) : SetupGuideStep {
    override val key = "discord-roles"
    override val order = 40
    override val docsLink = GuideDocs.link(key)
    override val requires = setOf(DiscordBotStep.KEY)
    override val fragment = "settings/guide-steps :: discordBindings"

    override fun status(): StepStatus {
        whitelistGate.state().problem?.let { return StepStatus.problem(UiMessage("guide.step.discord-roles.status.whitelist", it)) }
        val team = bindings.boundRoles()[RoleBindingPurpose.TEAM].orEmpty()
        return if (team.isEmpty()) StepStatus.open(UiMessage("guide.step.discord-roles.status.none"))
        else StepStatus.done(UiMessage("guide.step.discord-roles.status.bound", team.size))
    }

    override fun addTo(model: Model) {
        model.addAttribute("bindingSections", bindingForm.roleSections())
        model.addAttribute("bindingPart", BindingPart.ROLES)
    }
}

/** Where the panel posts and what it watches. Nothing is required; unbound events are skipped. */
@Component
class DiscordChannelsStep(
    private val bindings: DiscordBindingService,
    private val bindingForm: DiscordBindingForm,
    private val moduleService: ModuleService,
) : SetupGuideStep {
    override val key = "discord-channels"
    override val order = 50
    override val docsLink = GuideDocs.link(key)
    override val requires = setOf(DiscordBotStep.KEY)
    override val fragment = "settings/guide-steps :: discordBindings"

    override fun status(): StepStatus {
        val visible = ChannelBindingEvent.entries.filter { event -> event.module?.let { moduleService.isEnabled(it) } ?: true }
        val bound = visible.count { bindings.boundChannels()[it].orEmpty().isNotEmpty() }
        return if (bound == 0) StepStatus.open(UiMessage("guide.step.discord-channels.status.none"))
        else StepStatus.done(UiMessage("guide.step.discord-channels.status.bound", bound, visible.size))
    }

    override fun addTo(model: Model) {
        model.addAttribute("bindingSections", bindingForm.channelSections())
        model.addAttribute("bindingPart", BindingPart.CHANNELS)
    }
}
