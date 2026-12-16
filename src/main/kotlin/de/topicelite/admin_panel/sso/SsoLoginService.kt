package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service

/** Why a login through a provider did not get in; [code] goes into `/login?error=…`. */
enum class LoginError(val code: String) {
    PROVIDER("provider"),
    /** The provider is set up but cannot be used right now (discovery not reachable); set by `LoginStartFailureHandler`. */
    UNAVAILABLE("provider-unavailable"),
    NO_SUBJECT("sso-subject"),
    LINK_EXPIRED("link-expired"),
    IDENTITY_TAKEN("identity-taken"),
    DISCORD_TAKEN("discord-taken"),
    /** The callback found no started login (session gone, other window); set by `OAuth2LoginFailureHandler`. */
    EXPIRED("expired"),
    ;

    /** The sentence on the login page (`?error=<code>`). */
    val messageKey: String get() = "login.error.$code"

    companion object {
        fun of(code: String?): LoginError? = entries.find { it.code == code }
    }
}

/** What the login handler needs from a provider login once the Discord ID is known. */
data class SsoContext(
    val registrationId: RegistrationId,
    val providerName: String,
    val teamSource: TeamSource,
    val inTeamGroup: Boolean,
    val groups: List<String>,
)

sealed interface ProviderLogin {
    /** The identity is linked: log in as [discordId]. */
    data class Known(val discordId: DiscordId, val context: SsoContext) : ProviderLogin
    /** First login through the provider: Discord has to confirm the account once. */
    data class LinkRequired(val pending: PendingLink) : ProviderLogin
    data class Rejected(val error: LoginError) : ProviderLogin
}

sealed interface LinkResult {
    data class Linked(val context: SsoContext) : LinkResult
    data class Rejected(val error: LoginError) : LinkResult
}

/**
 * The provider part of the login: find the Discord ID behind an identity, link a new identity after the
 * Discord login, and carry groups into tool group and team flag. Discord stays the anchor: owners,
 * admins and every right hang at the Discord ID. Docs: `docs/login-providers.md`.
 */
@Service
class SsoLoginService(
    private val providers: LoginProviderRepository,
    private val groupMappings: LoginProviderGroupRepository,
    private val identities: UserLoginIdentityRepository,
    auditRepository: PanelAuditEntryRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val audit = LoginAuditTrail(auditRepository)
    private val rightsAudit = RightsAuditTrail(auditRepository)

    /** After the provider confirmed the person. Never trusts a provider that is unknown or switched off. */
    fun onProviderLogin(registrationId: RegistrationId, attributes: Map<String, Any?>): ProviderLogin {
        val provider = providers.findByRegistrationId(registrationId.value)?.takeIf { it.enabled }
            ?: return ProviderLogin.Rejected(LoginError.PROVIDER)
        val profile = SsoProfile.of(provider, attributes) ?: run {
            log.warn("Login through {} rejected: no usable value in the field '{}' (attributes: {})",
                registrationId, provider.subjectClaim, attributes.keys)
            return ProviderLogin.Rejected(LoginError.NO_SUBJECT)
        }
        val context = contextOf(provider, profile.groups)
        val identity = identities.findByProviderAndSubject(provider.registrationId, profile.subject)
            ?: return ProviderLogin.LinkRequired(
                PendingLink(RegistrationId.of(provider), provider.name, profile.subject, profile.name ?: profile.email, ArrayList(profile.groups))
            )
        identity.lastLoginAt = utcNow()
        identity.teamMember = context.inTeamGroup
        identities.save(identity)
        return ProviderLogin.Known(identity.user.discordId, context)
    }

    /**
     * The person just logged in with Discord as [user] while [pending] waited. Links the identity unless
     * it belongs to someone else or [user] already has another identity at the provider.
     */
    fun completeLink(pending: PendingLink, user: User, actor: String): LinkResult {
        if (pending.expired) return LinkResult.Rejected(LoginError.LINK_EXPIRED)
        val provider = providers.findByRegistrationId(pending.provider.value)?.takeIf { it.enabled }
            ?: return LinkResult.Rejected(LoginError.PROVIDER)
        val context = contextOf(provider, pending.groups)
        identities.findByProviderAndSubject(provider.registrationId, pending.subject)?.let { existing ->
            return if (existing.user.id == user.id) LinkResult.Linked(context) else LinkResult.Rejected(LoginError.IDENTITY_TAKEN)
        }
        val userId = user.id ?: return LinkResult.Rejected(LoginError.PROVIDER)
        if (identities.findByUserIdAndProvider(userId, provider.registrationId) != null) {
            return LinkResult.Rejected(LoginError.DISCORD_TAKEN)
        }
        if (!saveLink(provider, pending, user, context)) return LinkResult.Rejected(LoginError.DISCORD_TAKEN)
        audit.identityLinked(RegistrationId.of(provider), user.discordId, actor)
        log.info("Login identity of {} linked to discordId={}", provider.registrationId, user.discordIdLong)
        return LinkResult.Linked(context)
    }

    /**
     * Carries the groups of a provider login into [webUser] (not saved): the first mapped group gives its
     * tool group, and without a match a tool group that came from a mapping is taken away; groups not
     * mapped leave a hand-picked tool group alone. With [TeamSource.SSO_GROUP] the team flag follows the group.
     */
    fun applyTo(context: SsoContext, webUser: WebUser) {
        if (webUser.icOnly) return
        val provider = providers.findByRegistrationId(context.registrationId.value) ?: return
        val mappings = provider.id?.let(groupMappings::findAllByProviderIdOrderBySortOrderAscIdAsc).orEmpty()
        if (mappings.isNotEmpty()) applyToolGroup(context, webUser, mappings)
        if (context.teamSource == TeamSource.SSO_GROUP) {
            webUser.webUserActive = context.inTeamGroup || webUser.discordRoles.isNotEmpty()
        }
    }

    /** `false` when another link won: two links at the same moment are decided by the unique keys. */
    private fun saveLink(provider: LoginProvider, pending: PendingLink, user: User, context: SsoContext): Boolean {
        val now = utcNow()
        return try {
            identities.saveAndFlush(
                UserLoginIdentity(user = user, provider = provider.registrationId, subject = pending.subject,
                    teamMember = context.inTeamGroup, linkedAt = now, lastLoginAt = now)
            )
            true
        } catch (_: DataIntegrityViolationException) {
            false
        }
    }

    private fun applyToolGroup(context: SsoContext, webUser: WebUser, mappings: List<LoginProviderGroup>) {
        val match = mappings.firstOrNull { it.groupName in context.groups }?.toolGroup
        val current = webUser.toolPermissionGroup
        val managed = mappings.mapNotNull { it.toolGroup.id }.toSet()
        val wanted = match ?: current?.takeIf { it.id !in managed }
        if (wanted?.id != current?.id) {
            log.info("Tool group of discordId={} from {}: {} -> {}", webUser.user.discordIdLong, context.registrationId, current?.name, wanted?.name)
            webUser.toolPermissionGroup = wanted
            rightsAudit.memberToolGroup(webUser, current, wanted, RightsAuditTrail.provider(context.registrationId.value))
        }
    }

    private fun contextOf(provider: LoginProvider, groups: List<String>) = SsoContext(
        registrationId = RegistrationId.of(provider),
        providerName = provider.name,
        teamSource = provider.teamSource,
        inTeamGroup = provider.teamGroup?.let { it in groups } ?: false,
        groups = groups,
    )
}
