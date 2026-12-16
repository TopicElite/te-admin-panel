package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.driver.handler.GameDataServerInterceptor
import de.topicelite.admin_panel.driver.handler.WebUserAuthorizationInterceptor
import de.topicelite.admin_panel.modules.ModuleGuardInterceptor
import de.topicelite.admin_panel.onboarding.SetupGuideReturn
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig(
    private val webUserAuthorizationInterceptor: WebUserAuthorizationInterceptor,
    private val moduleGuardInterceptor: ModuleGuardInterceptor,
    private val setupGuideReturn: SetupGuideReturn,
    private val gameDataServerInterceptor: GameDataServerInterceptor,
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
                // Persönliche API-Tokens: Konto und Rechte prüft der Bearer-Filter selbst (ApiTokenService)
                "/api/v1/**"
            )
        // Routen abgeschalteter Module → 404, auch unter /api/v1/** (docs/modules.md)
        registry.addInterceptor(moduleGuardInterceptor)
            .excludePathPatterns("/error", "/css/**", "/js/**", "/pictures/**", "/branding/**", "/vendor/**")
        // Forms of the setup guide land back on their step (docs/setup-guide.md)
        registry.addInterceptor(setupGuideReturn).addPathPatterns("/settings/**")
        // Game data pages read from the server the user picked (GameDataServers, docs/servers.md)
        registry.addInterceptor(gameDataServerInterceptor).addPathPatterns("/fivem/**")
    }
}
