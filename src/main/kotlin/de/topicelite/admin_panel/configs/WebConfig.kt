package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.driver.handler.GameDataServerInterceptor
import de.topicelite.admin_panel.driver.handler.WebUserAuthorizationInterceptor
import de.topicelite.admin_panel.modules.ModuleGuardInterceptor
import de.topicelite.admin_panel.onboarding.SetupGuideReturn
import de.topicelite.admin_panel.services.fivem.BridgeRouteKindInterceptor
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig(
    private val webUserAuthorizationInterceptor: WebUserAuthorizationInterceptor,
    private val moduleGuardInterceptor: ModuleGuardInterceptor,
    private val setupGuideReturn: SetupGuideReturn,
    private val gameDataServerInterceptor: GameDataServerInterceptor,
    private val bridgeRouteKindInterceptor: BridgeRouteKindInterceptor,
) : WebMvcConfigurer {

    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(webUserAuthorizationInterceptor)
            .excludePathPatterns(
                "/login",
                "/login/**",
                "/no-access",
                "/setup",
                "/setup/**",
                "/error",
                "/css/**",
                "/js/**",
                "/pictures/**",
                "/branding/**",
                "/favicon.ico",
                // Personal API tokens: the bearer filter checks account and rights itself (ApiTokenService)
                "/api/v1/**"
            )
        // Routes of disabled modules → 404, also below /api/v1/** (docs/modules.md)
        registry.addInterceptor(moduleGuardInterceptor)
            .excludePathPatterns("/error", "/css/**", "/js/**", "/pictures/**", "/branding/**", "/vendor/**")
        // Forms of the setup guide land back on their step (docs/setup-guide.md)
        registry.addInterceptor(setupGuideReturn).addPathPatterns("/settings/**")
        // Game data pages read from the server the user picked (GameDataServers, docs/servers.md)
        registry.addInterceptor(gameDataServerInterceptor).addPathPatterns("/fivem/**")
        // Player data only from the main server, rights and settings from every server (docs/servers.md)
        registry.addInterceptor(bridgeRouteKindInterceptor).addPathPatterns("/api/fivem/**", "/api/internal/**")
    }
}
