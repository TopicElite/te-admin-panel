package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import de.topicelite.admin_panel.sso.LoginProviderOverview
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/**
 * Further login providers (OIDC, OAuth2). Optional: without one the step stays open until the owner
 * skips it — "done" from the start would count as set up and keep a fresh owner from landing on the
 * guide (`SetupGuide.landingPageAfterLogin`). A provider that is switched on but does not work is a
 * problem: its button is missing from the login page. Owner-only like the tab "Anmeldung".
 */
@Component
class LoginProvidersStep(private val overview: LoginProviderOverview) : SetupGuideStep {
    override val key = "login-providers"
    override val order = 90
    override val docsLink = GuideDocs.link(key)
    override val ownerOnly = true
    override val fragment = "settings/guide-steps :: loginProviders"

    override fun status(): StepStatus {
        val rows = overview.rows()
        val broken = rows.filter { it.provider.enabled && !it.ready }
        return when {
            broken.isNotEmpty() -> StepStatus.problem(
                StepStatus.join(broken.map { UiMessage("guide.step.login-providers.status.broken", it.provider.name, it.error) }, StepStatus.SEMICOLON)
            )
            rows.none { it.ready } -> StepStatus.open(UiMessage("guide.step.login-providers.status.optional"))
            else -> StepStatus.done(UiMessage("guide.step.login-providers.status.ready", rows.filter { it.ready }.map { it.provider.name }))
        }
    }

    override fun addTo(model: Model) {
        model.addAttribute("loginProviders", overview.rows())
    }
}
