package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.i18n.Translatable
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.Length
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/** How the panel learns the provider's addresses and the identity of the person. Name on screen: `login-provider.kind.*`. */
enum class LoginProviderKind : Translatable {
    /** Issuer URL plus discovery; ID, name, e-mail and groups come from the ID token and the user info. */
    OIDC,

    /** Three addresses by hand; the fields of the user info response are named in the provider. */
    OAUTH2,
    ;

    override val labelKey: String get() = "login-provider.kind." + name.lowercase()
}

/** Where team membership comes from for logins through a provider. Name on screen: `login-provider.team-source.*`. */
enum class TeamSource : Translatable {
    /** As with Discord: the team role in Discord decides. */
    DISCORD_ROLE,

    /** A group of the provider ([LoginProvider.teamGroup]) decides; needs no Discord bot. */
    SSO_GROUP,
    ;

    override val labelKey: String get() = "login-provider.team-source." + name.lowercase().replace('_', '-')
}

/**
 * A login provider besides Discord, edited under Settings → Anmeldung. Discord stays mandatory:
 * the first login through a provider links the identity to a Discord account ([UserLoginIdentity]).
 *
 * [clientSecretCipher] holds `SecretCipher` output and never reaches a template.
 * Docs: `docs/login-providers.md`.
 */
@Entity
@Table(name = "login_provider")
class LoginProvider(
    /** Path segment of `/oauth2/authorization/…` and the redirect URI. Fixed once the provider exists. */
    @Column(name = "registration_id", length = 32, nullable = false, unique = true, updatable = false)
    var registrationId: String = "",
    /** Shown on the login button. */
    @Column(length = 60, nullable = false)
    var name: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var kind: LoginProviderKind = LoginProviderKind.OIDC,
    @Column(nullable = false)
    var enabled: Boolean = true,
    @Column(nullable = false)
    var sortOrder: Int = 0,
    @Column(length = 255, nullable = false)
    var clientId: String = "",
    @Column(length = Length.LONG32)
    var clientSecretCipher: String? = null,

    /** OIDC: the issuer; the ID token must carry exactly this `iss`. */
    @Column(length = 255)
    var issuerUri: String? = null,
    /** OIDC: where the panel reads the discovery document, if it reaches the provider under another address than the browser. */
    @Column(length = 255)
    var discoveryUri: String? = null,
    @Column(length = 255)
    var authorizationUri: String? = null,
    @Column(length = 255)
    var tokenUri: String? = null,
    @Column(length = 255)
    var userInfoUri: String? = null,
    /** Space-separated. */
    @Column(length = 255, nullable = false)
    var scopes: String = "",

    /** Field with the stable ID of the person. OIDC: always `sub`. */
    @Column(length = 128, nullable = false)
    var subjectClaim: String = SUBJECT_CLAIM_OIDC,
    @Column(length = 128)
    var nameClaim: String? = null,
    @Column(length = 128)
    var emailClaim: String? = null,
    @Column(length = 128)
    var groupsClaim: String? = null,
    @Column(nullable = false)
    var pkce: Boolean = true,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var teamSource: TeamSource = TeamSource.DISCORD_ROLE,
    /** With [TeamSource.SSO_GROUP]: members of this group count as team. */
    @Column(length = 255)
    var teamGroup: String? = null,

    var updatedAt: LocalDateTime = utcNow(),
    var updatedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val hasSecret: Boolean get() = !clientSecretCipher.isNullOrEmpty()

    val scopeSet: Set<String> get() = scopes.split(' ', ',').map { it.trim() }.filter { it.isNotEmpty() }.toCollection(LinkedHashSet())

    /**
     * What the subjects of this provider are unique within. Changes when the provider points to another
     * identity source: then the stored links no longer prove anything ([LoginProviderService]).
     */
    val identitySource: String
        get() = when (kind) {
            LoginProviderKind.OIDC -> "oidc:" + issuerUri.orEmpty()
            LoginProviderKind.OAUTH2 -> "oauth2:" + userInfoUri.orEmpty() + "#" + subjectClaim
        }

    override fun equals(other: Any?): Boolean = other is LoginProvider && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "LoginProvider($registrationId)"

    companion object {
        const val SUBJECT_CLAIM_OIDC = "sub"
    }
}

/** A group claim of a provider that gives its members a tool group. The first match in [sortOrder] wins. */
@Entity
@Table(name = "login_provider_group")
class LoginProviderGroup(
    @ManyToOne(optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    var provider: LoginProvider = LoginProvider(),
    @Column(length = 255, nullable = false)
    var groupName: String = "",
    @ManyToOne(optional = false)
    @JoinColumn(name = "tool_group_id", nullable = false)
    var toolGroup: ToolPermissionGroup = ToolPermissionGroup(),
    @Column(nullable = false)
    var sortOrder: Int = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is LoginProviderGroup && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "LoginProviderGroup($groupName)"
}

interface LoginProviderRepository : JpaRepository<LoginProvider, Long> {
    fun findAllByOrderBySortOrderAscIdAsc(): List<LoginProvider>
    fun findByRegistrationId(registrationId: String): LoginProvider?
}

interface LoginProviderGroupRepository : JpaRepository<LoginProviderGroup, Long> {
    fun findAllByProviderIdOrderBySortOrderAscIdAsc(providerId: Long): List<LoginProviderGroup>
    fun deleteAllByProviderId(providerId: Long)
    fun deleteAllByToolGroupId(toolGroupId: Long)
}
