package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.enums.ApiTokenScope
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import de.topicelite.admin_panel.entities.WebUserPermissions
import java.time.LocalDateTime

/** Wer hinter einer `/api/v1`-Anfrage steht. Nur in der API-Kette gesetzt, nie in einer Session. */
data class ApiPrincipal(
    val tokenId: Long,
    val tokenName: String,
    val displayPrefix: String,
    val webUserId: Long,
    val username: String,
    val scopes: Set<ApiTokenScope>,
    val expiresAt: LocalDateTime,
    /** Effektive Rechte des Besitzers **zum Zeitpunkt dieser Anfrage** (Kopie, nie speichern). */
    val permissions: WebUserPermissions,
    val administrator: Boolean,
)

/**
 * Authentifizierung über einen persönlichen API-Token. Authorities = **wirksame** Scopes (`SCOPE_<key>`),
 * also schon geschnitten mit den aktuellen Rechten des Besitzers. Bewusst kein `OAuth2AuthenticationToken`:
 * `DiscordOAuth2Service.getWebUser` wirft für diese Klasse, ein Token kommt so an keinem Browser-Controller vorbei.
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
