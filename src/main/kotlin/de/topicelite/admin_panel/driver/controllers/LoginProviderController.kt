package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.sso.LoginProvider
import de.topicelite.admin_panel.sso.LoginProviderChangedEvent
import de.topicelite.admin_panel.sso.LoginProviderForm
import de.topicelite.admin_panel.sso.LoginProviderKind
import de.topicelite.admin_panel.sso.LoginProviderRegistrations
import de.topicelite.admin_panel.sso.LoginProviderSaveResult
import de.topicelite.admin_panel.sso.LoginProviderService
import de.topicelite.admin_panel.sso.OidcDiscovery
import de.topicelite.admin_panel.sso.RegistrationId
import de.topicelite.admin_panel.sso.TeamSource
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.context.ApplicationEventPublisher
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/**
 * `/settings/login/providers`: further login providers (OIDC, OAuth2) below the tab "Anmeldung".
 * Admins see them, only owners change them — they decide who gets in, like the Discord login.
 * Docs: `docs/login-providers.md`.
 */
@Controller
@RequestMapping("/settings/login/providers")
class LoginProviderController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val providers: LoginProviderService,
    private val registrations: LoginProviderRegistrations,
    private val toolGroups: ToolPermissionGroupRepository,
    private val settingsTabs: SettingsTabs,
    private val events: ApplicationEventPublisher,
    private val messages: PanelMessages,
) {
    @GetMapping("/new")
    fun new(model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        return form(model, webUser, null, LoginProviderForm.new())
    }

    @PostMapping("/new")
    fun create(
        @ModelAttribute("form") form: LoginProviderForm,
        model: Model,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = owner(authentication, redirectAttributes) ?: return LOGIN_TAB
        return when (val result = providers.create(form, webUser.auditActor)) {
            is LoginProviderSaveResult.Rejected -> form(model, webUser, null, form, result.problems)
            is LoginProviderSaveResult.Saved -> saved(result, redirectAttributes)
        }
    }

    @GetMapping("/{id}")
    fun edit(@PathVariable id: String, model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val provider = providers.find(RegistrationId.parse(id)) ?: return LOGIN_TAB
        return form(model, webUser, provider, LoginProviderForm.of(provider, providers.mappings(provider)))
    }

    @PostMapping("/{id}")
    fun update(
        @PathVariable id: String,
        @ModelAttribute("form") form: LoginProviderForm,
        model: Model,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = owner(authentication, redirectAttributes) ?: return LOGIN_TAB
        val registrationId = RegistrationId.parse(id) ?: return LOGIN_TAB
        return when (val result = providers.update(registrationId, form, webUser.auditActor)) {
            null -> LOGIN_TAB
            is LoginProviderSaveResult.Rejected -> form(model, webUser, providers.find(registrationId), form, result.problems)
            is LoginProviderSaveResult.Saved -> saved(result, redirectAttributes)
        }
    }

    /** Reads the discovery document again instead of waiting for the cached failure to expire. */
    @PostMapping("/{id}/check")
    fun check(@PathVariable id: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        administrator(authentication) ?: return NO_PERMISSION
        val provider = providers.find(RegistrationId.parse(id)) ?: return LOGIN_TAB
        events.publishEvent(LoginProviderChangedEvent(RegistrationId.of(provider)))
        val state = registrations.state(provider)
        if (state.error == null) redirectAttributes.addFlashAttribute("success", messages.get("login-provider.flash.ready"))
        else redirectAttributes.addFlashAttribute("errors", listOf(messages.get(state.error)))
        return detail(provider.registrationId)
    }

    @PostMapping("/{id}/clear-secret")
    fun clearSecret(@PathVariable id: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = owner(authentication, redirectAttributes) ?: return LOGIN_TAB
        RegistrationId.parse(id)?.let { providers.clearSecret(it, webUser.auditActor) }
        redirectAttributes.addFlashAttribute("success", messages.get("login-provider.flash.secret-cleared"))
        return detail(id)
    }

    @PostMapping("/{id}/identities/{identityId}/delete")
    fun unlink(
        @PathVariable id: String,
        @PathVariable identityId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = owner(authentication, redirectAttributes) ?: return LOGIN_TAB
        if (RegistrationId.orNull(id)?.let { providers.unlink(it, identityId, webUser.auditActor) } == true) {
            redirectAttributes.addFlashAttribute("success", messages.get("login-provider.flash.unlinked"))
        }
        return detail(id)
    }

    @PostMapping("/{id}/delete")
    fun delete(
        @PathVariable id: String,
        @RequestParam(defaultValue = "") confirmName: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = owner(authentication, redirectAttributes) ?: return LOGIN_TAB
        val provider = providers.find(RegistrationId.parse(id)) ?: return LOGIN_TAB
        if (!ConfirmName.matches(confirmName, provider.name)) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("login-provider.delete.mismatch", provider.name)))
            return detail(provider.registrationId)
        }
        providers.delete(RegistrationId.of(provider), webUser.auditActor)
        redirectAttributes.addFlashAttribute("success", messages.get("login-provider.flash.deleted", provider.name))
        return LOGIN_TAB
    }

    private fun form(
        model: Model,
        webUser: WebUser,
        provider: LoginProvider?,
        form: LoginProviderForm,
        problems: List<UiMessage> = emptyList(),
    ): String {
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingCategory.LOGIN.slug)
        model.addAttribute("readOnly", !webUser.panelOwner)
        model.addAttribute("provider", provider)
        model.addAttribute("form", form)
        model.addAttribute("kinds", LoginProviderKind.entries)
        model.addAttribute("teamSources", TeamSource.entries)
        model.addAttribute("toolGroupNames", toolGroups.findByOrderByNameAsc().map { it.name })
        model.addAttribute("redirectUri", registrations.redirectUriOf(provider?.registrationId ?: messages.get("login-provider.redirect-placeholder")))
        if (provider != null) {
            model.addAttribute("state", registrations.state(provider))
            model.addAttribute("identities", providers.identities(provider))
            if (provider.kind == LoginProviderKind.OIDC) model.addAttribute("discoveryLocation", OidcDiscovery.locationOf(provider))
        }
        if (problems.isNotEmpty()) model.addAttribute("errors", problems.map { messages.get(it) })
        return "settings/login-provider"
    }

    private fun saved(result: LoginProviderSaveResult.Saved, redirectAttributes: RedirectAttributes): String {
        redirectAttributes.addFlashAttribute("success", messages.get("login-provider.flash.saved", result.provider.name))
        if (result.notes.isNotEmpty()) redirectAttributes.addFlashAttribute("errors", result.notes.map { messages.get(it) })
        return detail(result.provider.registrationId)
    }

    private fun administrator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    /** Changes are for owners only; admins get the message on the login tab. */
    private fun owner(authentication: Authentication, redirectAttributes: RedirectAttributes): WebUser? {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (webUser.panelOwner) return webUser
        redirectAttributes.addFlashAttribute("errors", listOf(messages.get("settings.login.owners-only")))
        return null
    }

    private val WebUser.auditActor: String get() = AuditActor.of(this)

    private fun detail(id: String) = "redirect:/settings/login/providers/$id"

    private companion object {
        const val LOGIN_TAB = "redirect:/settings/login"
    }
}
