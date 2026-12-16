package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.driver.handler.OAuth2LoginFailureHandler
import de.topicelite.admin_panel.driver.handler.OAuth2LoginSuccessHandler
import de.topicelite.admin_panel.driver.handler.SecurityAccessDeniedHandler
import de.topicelite.admin_panel.driver.handler.SecurityAuthenticationEntryPoint
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.services.apitoken.ApiErrors
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthenticationFilter
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter
import de.topicelite.admin_panel.services.apitoken.ApiTokenService
import de.topicelite.admin_panel.security.SecurityHeadersFilter
import de.topicelite.admin_panel.services.fivem.FiveMApiKeyFilterService
import de.topicelite.admin_panel.sso.DiscordLinkAuthorizationRequestResolver
import de.topicelite.admin_panel.sso.LoginStartFailureHandler
import org.springframework.security.config.ObjectPostProcessor
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.access.ExceptionTranslationFilter
import org.springframework.security.web.header.HeaderWriterFilter
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy
import org.springframework.security.web.context.NullSecurityContextRepository
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import jakarta.servlet.DispatcherType
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.authorization.AuthorizationManager
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.intercept.RequestAuthorizationContext

@Configuration
@EnableWebSecurity
class SecurityConfig(
    private val oAuth2LoginSuccessHandler: OAuth2LoginSuccessHandler,
    private val accessDeniedHandler: SecurityAccessDeniedHandler,
    private val authenticationEntryPoint: SecurityAuthenticationEntryPoint,
    private val oAuth2LoginFailureHandler: OAuth2LoginFailureHandler,
    private val loginStartFailureHandler: LoginStartFailureHandler,
) {

    // Login providers come from the settings: SettingsClientRegistrationRepository (setup/), not from properties.
    @Bean
    fun authorizedClientService(clientRegistrationRepository: ClientRegistrationRepository): OAuth2AuthorizedClientService {
        return InMemoryOAuth2AuthorizedClientService(clientRegistrationRepository)
    }

    /**
     * Persönliche API-Tokens: `/api/v1/…` mit `Authorization: Bearer tep_…`. Eigene Kette **vor** der
     * Browser-Kette, greift nur über den `securityMatcher` — für alle anderen Pfade bleibt alles beim Alten.
     *
     * - Kein Session-Cookie: `NullSecurityContextRepository` + STATELESS. Nur deshalb ist CSRF hier aus —
     *   mit Cookie-Anmeldung wäre das eine CSRF-Lücke.
     * - Kein OAuth2-Login, kein Basic/Form, kein Anonymous: ohne gültigen Token antwortet der Filter mit 401.
     * - Jeder Endpunkt braucht eine eigene Regel mit seinem Scope, alles andere ist `denyAll` (fail-closed).
     * Tiefe: `docs/api.md`.
     */
    @Bean
    @Order(1)
    fun apiSecurityFilterChain(
        http: HttpSecurity,
        apiTokenService: ApiTokenService,
        apiTokenRateLimiter: ApiTokenRateLimiter,
    ): SecurityFilterChain {
        http
            .securityMatcher(PathPatternRequestMatcher.pathPattern("/api/v1/**"))
            .authorizeHttpRequests { authorize ->
                authorize
                    .requestMatchers(HttpMethod.GET, "/api/v1/me", "/api/v1/changes").authenticated()
                    .requestMatchers(HttpMethod.POST, "/api/v1/deploy-requests")
                        .hasAuthority(ApiTokenScope.DEPLOY_CREATE.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/deploy-requests", "/api/v1/deploy-requests/*")
                        .hasAuthority(ApiTokenScope.DEPLOY_READ.authority)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/deploy-requests/*")
                        .hasAuthority(ApiTokenScope.DEPLOY_EDIT.authority)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/deploy-requests/*")
                        .hasAuthority(ApiTokenScope.DEPLOY_EDIT.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/dev-files")
                        .hasAuthority(ApiTokenScope.DEPLOY_BROWSE.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/deploy-servers")
                        .hasAnyAuthority(ApiTokenScope.DEPLOY_CREATE.authority, ApiTokenScope.DEPLOY_BROWSE.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/changelog-entries")
                        .hasAuthority(ApiTokenScope.CHANGELOG_ENTRIES.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/changelog-entries")
                        .hasAuthority(ApiTokenScope.CHANGELOG_ENTRIES.authority)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/changelog-entries/*")
                        .hasAuthority(ApiTokenScope.CHANGELOG_ENTRIES.authority)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/changelog-entries/*")
                        .hasAuthority(ApiTokenScope.CHANGELOG_ENTRIES.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/panel-changelog")
                        .hasAuthority(ApiTokenScope.PANEL_CHANGELOG.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/panel-changelog")
                        .hasAuthority(ApiTokenScope.PANEL_CHANGELOG.authority)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/panel-changelog/*")
                        .hasAuthority(ApiTokenScope.PANEL_CHANGELOG.authority)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/panel-changelog/*")
                        .hasAuthority(ApiTokenScope.PANEL_CHANGELOG.authority)
                    // txAdmin nur für Testserver — Live-Server weist ApiV1TxAdminController ab
                    .requestMatchers(HttpMethod.GET, "/api/v1/txadmin/servers", "/api/v1/txadmin/*/status", "/api/v1/txadmin/*/resources",
                        "/api/v1/txadmin/*/console", "/api/v1/txadmin/*/logs/system", "/api/v1/txadmin/*/logs/server")
                        .hasAuthority(ApiTokenScope.TXADMIN_TEST_READ.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/txadmin/*/resources")
                        .hasAuthority(ApiTokenScope.TXADMIN_TEST_RESOURCES.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/txadmin/*/console")
                        .hasAuthority(ApiTokenScope.TXADMIN_TEST_CONSOLE.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/txadmin/*/server")
                        .hasAuthority(ApiTokenScope.TXADMIN_TEST_CONTROL.authority)
                    // Inventar-Panel: lesen/schreiben je Bereich, Generieren nur auf Dev, Veröffentlichen = Deploy-Anfrage
                    .requestMatchers(HttpMethod.GET, "/api/v1/items", "/api/v1/items/*")
                        .hasAuthority(ApiTokenScope.ITEMS_READ.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/items")
                        .hasAuthority(ApiTokenScope.ITEMS_WRITE.authority)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/items/*")
                        .hasAuthority(ApiTokenScope.ITEMS_WRITE.authority)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/items/*")
                        .hasAuthority(ApiTokenScope.ITEMS_WRITE.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/shops", "/api/v1/shops/*", "/api/v1/sellshops", "/api/v1/sellshops/*")
                        .hasAuthority(ApiTokenScope.SHOPS_READ.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/shops", "/api/v1/sellshops")
                        .hasAuthority(ApiTokenScope.SHOPS_WRITE.authority)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/shops/*", "/api/v1/sellshops/*")
                        .hasAuthority(ApiTokenScope.SHOPS_WRITE.authority)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/shops/*", "/api/v1/sellshops/*")
                        .hasAuthority(ApiTokenScope.SHOPS_WRITE.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/crafting/categories", "/api/v1/crafting/categories/*",
                        "/api/v1/crafting/recipes", "/api/v1/crafting/recipes/*",
                        "/api/v1/crafting/workbenches", "/api/v1/crafting/workbenches/*")
                        .hasAuthority(ApiTokenScope.CRAFTING_READ.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/crafting/categories", "/api/v1/crafting/recipes",
                        "/api/v1/crafting/workbenches")
                        .hasAuthority(ApiTokenScope.CRAFTING_WRITE.authority)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/crafting/categories/*", "/api/v1/crafting/recipes/*",
                        "/api/v1/crafting/workbenches/*")
                        .hasAuthority(ApiTokenScope.CRAFTING_WRITE.authority)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/crafting/categories/*", "/api/v1/crafting/recipes/*",
                        "/api/v1/crafting/workbenches/*")
                        .hasAuthority(ApiTokenScope.CRAFTING_WRITE.authority)
                    .requestMatchers(HttpMethod.GET, "/api/v1/inventory/status")
                        .hasAnyAuthority(ApiTokenScope.ITEMS_READ.authority, ApiTokenScope.SHOPS_READ.authority,
                            ApiTokenScope.CRAFTING_READ.authority, ApiTokenScope.INVENTORY_GENERATE_DEV.authority,
                            ApiTokenScope.INVENTORY_PUBLISH.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/inventory/generate-dev")
                        .hasAuthority(ApiTokenScope.INVENTORY_GENERATE_DEV.authority)
                    .requestMatchers(HttpMethod.POST, "/api/v1/inventory/publish")
                        .hasAuthority(ApiTokenScope.INVENTORY_PUBLISH.authority)
                    .anyRequest().denyAll()
            }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .securityContext { it.securityContextRepository(NullSecurityContextRepository()) }
            .requestCache { it.disable() }
            .csrf { it.disable() }
            .anonymous { it.disable() }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .logout { it.disable() }
            .exceptionHandling { exceptions ->
                exceptions
                    .authenticationEntryPoint { _, response, _ ->
                        ApiErrors.write(response, 401, "UNAUTHORIZED", "Gültiger API-Token erforderlich.")
                    }
                    .accessDeniedHandler { request, response, _ ->
                        request.setAttribute(ApiTokenAuthenticationFilter.DETAIL_ATTRIBUTE, "MISSING_SCOPE")
                        ApiErrors.write(response, 403, "MISSING_SCOPE",
                            "Dem Token fehlt die Berechtigung für diesen Endpunkt, oder den Endpunkt gibt es nicht.")
                    }
            }
            // Vor dem ExceptionTranslationFilter: dann ist eine 403 der Scope-Regel schon geschrieben, wenn der
            // Filter nach der Anfrage den Status ins Protokoll schreibt (hinter ihm stünde dort noch 200)
            .addFilterBefore(ApiTokenAuthenticationFilter(apiTokenService, apiTokenRateLimiter), ExceptionTranslationFilter::class.java)

        return http.build()
    }

    @Bean
    fun securityFilterChain(http: HttpSecurity, clientRegistrationRepository: ClientRegistrationRepository): SecurityFilterChain {
        http
            .authorizeHttpRequests { authorize ->
                authorize
                    // ASYNC Dispatches erlauben (SSE Timeout-Handling), da der ursprüngliche Request bereits autorisiert war
                    .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                    // Setup and recovery: protected by the one-time code and the setup session (SetupService)
                    .requestMatchers("/setup", "/setup/**").permitAll()
                    .requestMatchers("/login", "/login/**", "/error", "/no-access", "/css/**", "/js/**", "/images/**", "/pictures/**", "/branding/**", "/vendor/**", "/favicon.ico").permitAll()
                    // Item images: public so ox_inventory (`inventory:imagepath`) can load them; ItemImageController checks the name
                    .requestMatchers(HttpMethod.GET, "/item-images/*").permitAll()
                    // FiveM API + interne Admin Panel Endpoints (/api/fivem/**, /api/internal/**) - Zugang nur,
                    // wenn FiveMApiKeyFilterService (läuft vor dieser Chain) Key und IP geprüft hat.
                    // Kein permitAll: erkennt der Filter einen Pfad nicht, bleibt er hier zu (fail-closed).
                    .requestMatchers(FiveMApiKeyFilterService.API_PATHS).access(AuthorizationManager<RequestAuthorizationContext> { _, context ->
                        AuthorizationDecision(context.request.getAttribute(FiveMApiKeyFilterService.VERIFIED_ATTRIBUTE) == true)
                    })
                    // Plane-Webhook - geschützt durch HMAC-Signatur (X-Plane-Signature) und
                    // dadurch, dass ufw Port 8081 nur aus dem Docker-Netz zulässt
                    .requestMatchers("/api/plane/**").permitAll()
                    .anyRequest().authenticated()
            }
            .csrf { csrf ->
                // CSRF für API-Endpoints deaktivieren. /api/anticheat/** bewusst NICHT: Session-Auth aus dem
                // Browser (user-view.js sendet X-CSRF-TOKEN)
                csrf.ignoringRequestMatchers("/api/fivem/**", "/api/internal/**", "/api/plane/**")
            }
            // S8: CSP with nonce and Permissions-Policy in SecurityHeadersFilter, the static headers here (docs/security.md)
            .addFilterBefore(SecurityHeadersFilter(), HeaderWriterFilter::class.java)
            .headers { headers ->
                headers
                    .frameOptions { it.deny() }
                    .referrerPolicy { it.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN) }
                    // Only on HTTPS requests (Spring's default matcher); not for subdomains the panel does not own
                    .httpStrictTransportSecurity { it.includeSubDomains(false).maxAgeInSeconds(HSTS_MAX_AGE_SECONDS) }
            }
            .exceptionHandling { exceptions ->
                exceptions
                    .accessDeniedHandler(accessDeniedHandler)
                    .authenticationEntryPoint(authenticationEntryPoint)
            }
            .oauth2Login { oauth2 ->
                oauth2
                    .loginPage("/login")
                    // Discord while linking a further login provider asks only for `identify` (docs/login-providers.md)
                    .authorizationEndpoint { it.authorizationRequestResolver(DiscordLinkAuthorizationRequestResolver(clientRegistrationRepository)) }
                    .successHandler(oAuth2LoginSuccessHandler)
                    .failureHandler(oAuth2LoginFailureHandler)
                // A login start for a provider that cannot be used goes back to /login instead of a 500
                oauth2.addObjectPostProcessor(object : ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter> {
                    override fun <O : OAuth2AuthorizationRequestRedirectFilter> postProcess(filter: O): O =
                        filter.apply { setAuthenticationFailureHandler(loginStartFailureHandler) }
                })
            }
            .logout { logout ->
                logout
                    .logoutUrl("/logout")
                    .logoutSuccessUrl("/login")
                    .invalidateHttpSession(true)
                    .clearAuthentication(true)
                    .deleteCookies("JSESSIONID")
            }

        return http.build()
    }

    private companion object {
        const val HSTS_MAX_AGE_SECONDS = 31_536_000L
    }
}
