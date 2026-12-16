package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleOverview
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/** Which functions the server needs. Done once anyone has switched a module; until then every module runs with its default. */
@Component
class ModulesStep(
    private val moduleService: ModuleService,
    private val overview: ModuleOverview,
) : SetupGuideStep {
    override val key = "modules"
    override val order = 20
    override val docsLink = GuideDocs.link(key)
    override val fragment = "settings/guide-steps :: modules"

    override fun status(): StepStatus {
        val on = moduleService.enabledModules().size
        val all = ModuleRegistry.modules.size
        return if (moduleService.anySwitched()) StepStatus.done(UiMessage("guide.step.modules.status.chosen", on, all))
        else StepStatus.open(UiMessage("guide.step.modules.status.default", on, all))
    }

    override fun addTo(model: Model) {
        model.addAttribute("moduleColumns", overview.columns())
        model.addAttribute("scriptModules", ModuleRegistry.modules.filter { it.script != null })
    }
}
