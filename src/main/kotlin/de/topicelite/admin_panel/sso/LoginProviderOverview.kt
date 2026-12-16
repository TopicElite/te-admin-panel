package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/** One provider in the list of the tab "Anmeldung" and of the setup guide. [error] = why it does not work (template: `${@panelMessages.get(r.error)}`). */
data class LoginProviderRow(val provider: LoginProvider, val error: UiMessage?, val identities: Long) {
    val ready: Boolean get() = provider.enabled && error == null
}

/** Providers with their state, for the pages that list them. */
@Component
class LoginProviderOverview(
    private val providers: LoginProviderService,
    private val registrations: LoginProviderRegistrations,
) {
    fun rows(): List<LoginProviderRow> = providers.all().map { provider ->
        LoginProviderRow(provider, if (provider.enabled) registrations.state(provider).error else null, providers.identityCount(provider))
    }
}
