package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.enums.ApiTokenScope
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import de.topicelite.admin_panel.entities.WebUserPermissions
import java.time.LocalDateTime

/** Who is behind an `/api/v1` request. Set only in the API chain, never in a session. */
data class ApiPrincipal(
    val tokenId: Long,
    val tokenName: String,
    val displayPrefix: String,
    val webUserId: Long,
    val username: String,
    val scopes: Set<ApiTokenScope>,
    val expiresAt: LocalDateTime,
    /** Effective rights of the owner **at the time of this request** (a copy, never store it). */
    val permissions: WebUserPermissions,
    val administrator: Boolean,
)

/**
 * Authentication by a personal API token. Authorities = **effective** scopes (`SCOPE_<key>`), already
 * intersected with the owner's current rights. Deliberately not an `OAuth2AuthenticationToken`:
 * `DiscordOAuth2Service.getWebUser` throws for this class, so a token gets past no browser controller.
 */
class ApiTokenAuthentication(private val apiPrincipal: ApiPrincipal) :
    AbstractAuthenticationToken(apiPrincipal.scopes.map { SimpleGrantedAuthority(it.authority) }) {

    init {
        isAuthenticated = true
    }

    override fun getCredentials(): Any? = null

    override fun getPrincipal(): ApiPrincipal = apiPrincipal

    override fun getName(): String = "api-token:${apiPrincipal.tokenId}"
}
