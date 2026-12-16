package de.topicelite.admin_panel.i18n

import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.core.user.OAuth2User
import org.springframework.web.servlet.LocaleResolver
import java.util.Locale

/**
 * Language of a request, in this order:
 * 1. the language the signed-in user picked in the profile (`web_user.language`),
 * 2. during the first-run setup: the language picked there ([SETUP_LANGUAGE], session only),
 * 3. the system language from the settings (`general.language`, Settings → Appearance, default English).
 *
 * The browser's `Accept-Language` does not count: nearly every browser sends one, so it would overrule the
 * system language the owner chose for nearly everyone. Whoever wants another language picks it in the profile.
 *
 * Resolved once per request and kept as a request attribute; the user's choice costs one small query.
 * The language is changed in the profile, never through this resolver ([setLocale] is not supported).
 */
class PanelLocaleResolver(
    private val webUsers: WebUserRepository,
    private val settings: SettingsService,
) : LocaleResolver {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun resolveLocale(request: HttpServletRequest): Locale {
        (request.getAttribute(ATTRIBUTE) as? PanelLanguage)?.let { return it.locale }
        val language = userLanguage(request) ?: setupLanguage(request) ?: systemLanguage()
        request.setAttribute(ATTRIBUTE, language)
        return language.locale
    }

    override fun setLocale(request: HttpServletRequest, response: HttpServletResponse?, locale: Locale?) {
        throw UnsupportedOperationException("The language is chosen in the profile (/profile/design)")
    }

    private fun userLanguage(request: HttpServletRequest): PanelLanguage? {
        // The security context, or the request's principal where no filter chain filled it (MockMvc). In the error
        // dispatch the context comes from the session only because the session filter runs there too (SpringSessionConfig)
        val authentication = SecurityContextHolder.getContext().authentication ?: request.userPrincipal as? Authentication
        val principal = authentication?.principal as? OAuth2User ?: return null
        val discordId = principal.getAttribute<Any>("id")?.toString()?.toLongOrNull() ?: return null
        // The error page renders even when the database is gone: then the system language decides.
        return runCatching { PanelLanguage.fromTag(webUsers.findLanguageByDiscordIdLong(discordId)) }
            .onFailure { log.debug("Language of the signed-in user not readable: {}", it.message) }
            .getOrNull()
    }

    private fun setupLanguage(request: HttpServletRequest): PanelLanguage? =
        runCatching { PanelLanguage.fromTag(request.getSession(false)?.getAttribute(SETUP_LANGUAGE) as? String) }.getOrNull()

    private fun systemLanguage(): PanelLanguage =
        runCatching { PanelLanguage.fromTag(settings.get(LanguageSettings.DEFAULT_LANGUAGE)) }.getOrNull() ?: PanelLanguage.DEFAULT

    companion object {
        private val ATTRIBUTE = PanelLocaleResolver::class.java.name + ".LANGUAGE"

        /** Session attribute with the tag picked as the first step of `/setup` (`SetupService.chooseLanguage`). */
        const val SETUP_LANGUAGE = "panel.setup.language"
    }
}
