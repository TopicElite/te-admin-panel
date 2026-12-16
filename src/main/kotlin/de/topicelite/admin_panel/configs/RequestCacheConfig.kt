package de.topicelite.admin_panel.configs

import jakarta.servlet.http.HttpServletRequest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.web.savedrequest.HttpSessionRequestCache
import org.springframework.security.web.savedrequest.RequestCache
import org.springframework.security.web.util.matcher.RequestMatcher

@Configuration
class RequestCacheConfig {

    @Bean
    fun requestCache(): RequestCache {
        val cache = HttpSessionRequestCache()
        // Nur echte Seitenanfragen cachen, keine statischen Ressourcen
        cache.setRequestMatcher(RequestMatcher { request: HttpServletRequest ->
            val uri = request.requestURI
            // Statische Ressourcen und favicon ausschließen
            !uri.startsWith("/favicon") &&
            !uri.startsWith("/css/") &&
            !uri.startsWith("/js/") &&
            !uri.startsWith("/images/") &&
            !uri.startsWith("/pictures/") &&
            !uri.endsWith(".ico") &&
            !uri.endsWith(".png") &&
            !uri.endsWith(".jpg") &&
            !uri.endsWith(".css") &&
            !uri.endsWith(".js")
        })
        return cache
    }
}
