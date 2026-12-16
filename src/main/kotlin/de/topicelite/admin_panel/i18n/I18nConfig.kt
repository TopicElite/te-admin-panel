package de.topicelite.admin_panel.i18n

import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.DispatcherServlet
import org.springframework.web.servlet.LocaleResolver

/**
 * Message source and language resolution of the panel. The bean names are the ones Spring looks up
 * (`messageSource`, `localeResolver`), so Spring Boot's own beans step aside and Thymeleaf's `#{…}`
 * reads [PanelMessageSource]. Docs: `docs/development.md#texts-and-languages`.
 */
@Configuration
class I18nConfig {

    @Bean("messageSource")
    fun messageSource(): PanelMessageSource = PanelMessageSource()

    @Bean(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
    fun localeResolver(webUsers: WebUserRepository, settings: SettingsService): LocaleResolver =
        PanelLocaleResolver(webUsers, settings)
}
