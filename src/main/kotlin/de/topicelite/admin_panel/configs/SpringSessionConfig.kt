package de.topicelite.admin_panel.configs

import jakarta.servlet.DispatcherType
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession
import org.springframework.session.web.http.SessionRepositoryFilter

/**
 * Sessions in der Panel-DB. Die Tabellen `SPRING_SESSION` und `SPRING_SESSION_ATTRIBUTES` legt
 * Liquibase an (`db/changelog/changes/002-spring-session.yaml`), passend zu jeder unterstützten DB.
 */
@Configuration
@EnableJdbcHttpSession(maxInactiveIntervalInSeconds = 86400) // 1 Tag
class SpringSessionConfig {

    /**
     * `@EnableJdbcHttpSession` replaces Spring Boot's session auto-configuration, and with it the registration of
     * the session filter for every dispatch. As a plain filter bean it would run for `REQUEST` only: the error
     * dispatch (`/error`) then sees no session, so no login, and error pages came in the system language instead
     * of the user's (CR-008). The same dispatcher types as Spring Boot's default.
     */
    @Bean
    fun sessionRepositoryFilterRegistration(filter: SessionRepositoryFilter<*>): FilterRegistrationBean<SessionRepositoryFilter<*>> =
        FilterRegistrationBean(filter).apply {
            setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR, DispatcherType.ASYNC)
            order = SessionRepositoryFilter.DEFAULT_ORDER
        }
}
