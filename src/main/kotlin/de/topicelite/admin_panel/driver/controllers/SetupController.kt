package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.TimeZoneSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.setup.SettingsClientRegistrationRepository
import de.topicelite.admin_panel.setup.SetupPurpose
import de.topicelite.admin_panel.setup.SetupService
import de.topicelite.admin_panel.setup.SetupService.RedeemResult
import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.util.Locale

/**
 * `/setup`: first-run setup and recovery with the one-time code ([SetupService]). Public (no login),
 * protected by the code and the setup session; 404 as soon as there is nothing to set up.
 * The page configures the system language (first step) and the login provider — nothing else.
 * Docs: `docs/owner-and-permissions.md`.
 */
@Controller
class SetupController(
    private val setupService: SetupService,
    private val settingsService: SettingsService,
    private val registrations: SettingsClientRegistrationRepository,
    private val owners: PanelOwners,
    private val messages: PanelMessages,
) {

    @GetMapping("/setup")
    fun show(request: HttpServletRequest, locale: Locale, model: Model): String {
        val session = request.getSession(false)
        if (!setupService.isAvailable(session)) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        // The forms need the CSRF token, and the token needs a session. Created while rendering, it came
        // too late: the page is larger than the response buffer, the response was committed, and a first
        // visit without a session cookie got a page cut off at the first form.
        request.getSession(true)

        model.addAttribute("languages", PanelLanguage.entries)
        model.addAttribute("currentLanguage", PanelLanguage.fromTag(locale.language) ?: PanelLanguage.DEFAULT)
        // Time zone of the first step: picked in this session, else a stored/pre-set one, else empty (the browser suggests)
        val chosenZone = setupService.chosenTimeZone(request.getSession(false))
        model.addAttribute("timeZoneChosen", chosenZone != null)
        model.addAttribute("timeZone", chosenZone ?: settingsService.text(TimeZoneSettings.TIME_ZONE).takeIf { settingsService.isSet(TimeZoneSettings.TIME_ZONE) }.orEmpty())

        val flow = setupService.openFlow()
        val granted = setupService.hasGrant(session)
        val probeId = if (granted) setupService.probeId(session) else null
        model.addAttribute("recovery", flow?.purpose == SetupPurpose.RECOVERY)
        model.addAttribute("granted", granted)
        model.addAttribute("codeUsable", flow != null && flow.redeemedAt == null)
        model.addAttribute("codeFile", setupService.dataDir().resolve(SetupService.CODE_FILE).toAbsolutePath().toString())
        if (granted) {
            model.addAttribute("redirectUrl", registrations.discordRedirectUri(ServletUriComponentsBuilder.fromContextPath(request).toUriString()))
            model.addAttribute("baseUrlUnset", !registrations.hasPanelBaseUrl())
            // After a refused entry the flash attribute keeps what was typed (the secret is never sent back)
            model.addAttribute("clientId", model.getAttribute(TYPED_CLIENT_ID) ?: settingsService.text(LoginSettings.DISCORD_CLIENT_ID))
            model.addAttribute("secretSet", settingsService.isSet(LoginSettings.DISCORD_CLIENT_SECRET))
            model.addAttribute("providerReady", registrations.isConfigured())
            model.addAttribute("probeId", probeId)
            model.addAttribute("ownersEmpty", owners.unset())
            model.addAttribute("ownersProperty", PanelOwners.ENV_NAME)
            probeId?.let { model.addAttribute("propertyLine", "PANEL_OWNERS=$it") }
        }
        return "setup/setup"
    }

    /** First step: the system language. The page switches at once; stored once this session holds the code. */
    @PostMapping("/setup/language")
    fun chooseLanguage(@RequestParam language: String, request: HttpServletRequest): String {
        if (!setupService.isAvailable(request.getSession(false))) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        setupService.chooseLanguage(request.getSession(true), language)
        return "redirect:/setup"
    }

    /** First step, second field: the system time zone. Stored like the language. */
    @PostMapping("/setup/time-zone")
    fun chooseTimeZone(@RequestParam timeZone: String, request: HttpServletRequest, redirect: RedirectAttributes): String {
        if (!setupService.isAvailable(request.getSession(false))) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        if (!setupService.chooseTimeZone(request.getSession(true), timeZone)) {
            redirect.addFlashAttribute("error", messages.get(UiMessage("setup.time-zone.invalid", timeZone)))
        }
        return "redirect:/setup"
    }

    @PostMapping("/setup/code")
    fun redeem(
        @RequestParam code: String,
        // What the first step showed without a click: the page's language and the zone suggested by the browser
        @RequestParam(required = false) shownLanguage: String?,
        @RequestParam(required = false) shownTimeZone: String?,
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        if (!setupService.isAvailable(request.getSession(false))) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val result = setupService.redeem(code, ClientAddress.of(request), request.getSession(true), shownLanguage, shownTimeZone)
        val message = when (result) {
            RedeemResult.Ok -> null
            RedeemResult.Wrong -> UiMessage("setup.error.code-wrong")
            RedeemResult.NoCode -> UiMessage("setup.error.no-code")
            RedeemResult.Expired -> UiMessage("setup.error.code-expired")
            RedeemResult.AlreadyUsed -> UiMessage("setup.error.code-used")
            is RedeemResult.Locked -> UiMessage("setup.error.locked", result.seconds)
        }
        message?.let { redirect.addFlashAttribute("error", messages.get(it)) }
        return "redirect:/setup"
    }

    @PostMapping("/setup/discord")
    fun saveDiscord(
        @RequestParam clientId: String,
        @RequestParam(required = false, defaultValue = "") clientSecret: String,
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        val session = request.getSession(false) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        if (!setupService.isAvailable(session)) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val error = setupService.saveDiscord(session, clientId.trim(), clientSecret.trim())
        if (error != null) {
            redirect.addFlashAttribute("error", messages.get(error))
            redirect.addFlashAttribute(TYPED_CLIENT_ID, clientId.trim())
        }
        else redirect.addFlashAttribute("success", messages.get("setup.discord.saved"))
        return "redirect:/setup"
    }

    @PostMapping("/setup/adopt")
    fun adopt(request: HttpServletRequest, redirect: RedirectAttributes): String {
        val session = request.getSession(false) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        if (!setupService.adoptProbeId(session)) {
            if (!setupService.isAvailable(session)) throw ResponseStatusException(HttpStatus.NOT_FOUND)
            redirect.addFlashAttribute("error", messages.get("setup.error.adopt-only-without-owners", PanelOwners.PROPERTY))
            return "redirect:/setup"
        }
        // Now an owner: log in for real
        return "redirect:/oauth2/authorization/${SettingsClientRegistrationRepository.DISCORD}"
    }

    companion object {
        const val TYPED_CLIENT_ID = "typedClientId"
    }
}
