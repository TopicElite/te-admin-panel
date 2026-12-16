package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.i18n.UiMessage
import java.net.URI

/**
 * Input of the provider form. A blank [clientSecret] keeps the stored one. [groupMappings] is one
 * mapping per line, `group = tool group`, first match wins. Bound by Spring from form fields.
 */
data class LoginProviderForm(
    val name: String = "",
    val kind: LoginProviderKind = LoginProviderKind.OIDC,
    val enabled: Boolean = false,
    val sortOrder: Int = 0,
    val clientId: String = "",
    val clientSecret: String = "",
    val issuerUri: String = "",
    val discoveryUri: String = "",
    val authorizationUri: String = "",
    val tokenUri: String = "",
    val userInfoUri: String = "",
    val scopes: String = DEFAULT_OIDC_SCOPES,
    val subjectClaim: String = "",
    val nameClaim: String = DEFAULT_OIDC_NAME_CLAIM,
    val emailClaim: String = DEFAULT_OIDC_EMAIL_CLAIM,
    val groupsClaim: String = "",
    val pkce: Boolean = false,
    val teamSource: TeamSource = TeamSource.DISCORD_ROLE,
    val teamGroup: String = "",
    val groupMappings: String = "",
) {
    /** One line of [groupMappings]. */
    data class Mapping(val group: String, val toolGroup: String)

    /** Everything except registration ID, secret and group mappings. Fields the [kind] does not use are cleared. */
    fun applyTo(provider: LoginProvider) {
        val oidc = kind == LoginProviderKind.OIDC
        provider.name = name.trim()
        provider.kind = kind
        provider.enabled = enabled
        provider.sortOrder = sortOrder
        provider.clientId = clientId.trim()
        provider.issuerUri = if (oidc) address(issuerUri) else null
        provider.discoveryUri = if (oidc) address(discoveryUri) else null
        provider.authorizationUri = if (oidc) null else address(authorizationUri)
        provider.tokenUri = if (oidc) null else address(tokenUri)
        provider.userInfoUri = if (oidc) null else address(userInfoUri)
        provider.scopes = scopeList().joinToString(" ")
        provider.subjectClaim = if (oidc) LoginProvider.SUBJECT_CLAIM_OIDC else subjectClaim.trim()
        provider.nameClaim = filled(nameClaim)
        provider.emailClaim = filled(emailClaim)
        provider.groupsClaim = filled(groupsClaim)
        provider.pkce = pkce
        provider.teamSource = teamSource
        provider.teamGroup = if (teamSource == TeamSource.SSO_GROUP) filled(teamGroup) else null
    }

    /** OIDC always asks for `openid`. */
    fun scopeList(): List<String> {
        val listed = scopes.split(' ', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return if (kind == LoginProviderKind.OIDC && "openid" !in listed) listOf("openid") + listed else listed
    }

    /** Parsed [groupMappings]; lines without `=` or with an empty side are reported by [problems]. */
    fun mappings(): List<Mapping> = mappingLines().mapNotNull(::parseMapping)

    /**
     * What is wrong with the form, as messages for the person (`login-provider.problem.*`, the field names
     * `login-provider.field.*`). Tool group names are checked by the service.
     */
    fun problems(): List<UiMessage> =
        identityProblems() + addressProblems() + claimProblems() + scopeProblems() + teamProblems() + mappingProblems()

    private fun identityProblems(): List<UiMessage> = buildList {
        if (name.isBlank()) add(missing(FIELD_NAME))
        if (name.trim().length > MAX_NAME) add(tooLong(FIELD_NAME, MAX_NAME))
        if (clientId.isBlank()) add(missing(FIELD_CLIENT_ID))
        if (clientId.trim().length > MAX_ADDRESS) add(tooLong(FIELD_CLIENT_ID, MAX_ADDRESS))
    }

    private fun addressProblems(): List<UiMessage> = buildList {
        if (kind == LoginProviderKind.OIDC) {
            requireAddress(FIELD_ISSUER, issuerUri, required = true)
            requireAddress(FIELD_DISCOVERY, discoveryUri, required = false)
        } else {
            requireAddress(FIELD_AUTHORIZATION, authorizationUri, required = true)
            requireAddress(FIELD_TOKEN, tokenUri, required = true)
            requireAddress(FIELD_USER_INFO, userInfoUri, required = true)
            if (subjectClaim.isBlank()) add(missing(FIELD_SUBJECT))
        }
    }

    private fun claimProblems(): List<UiMessage> =
        listOf(
            FIELD_SUBJECT to subjectClaim, FIELD_NAME_CLAIM to nameClaim,
            FIELD_EMAIL_CLAIM to emailClaim, FIELD_GROUPS_CLAIM to groupsClaim,
        ).filter { (_, value) -> value.isNotBlank() && !CLAIM.matches(value.trim()) }
            .map { (field, _) -> UiMessage("login-provider.problem.claim", UiMessage(field)) }

    private fun scopeProblems(): List<UiMessage> = buildList {
        if (scopeList().joinToString(" ").length > MAX_ADDRESS) add(tooLong(FIELD_SCOPES, MAX_ADDRESS))
        if (scopeList().any { !SCOPE.matches(it) }) add(UiMessage("login-provider.problem.scopes"))
    }

    private fun teamProblems(): List<UiMessage> = buildList {
        if (teamSource == TeamSource.SSO_GROUP) {
            if (groupsClaim.isBlank()) add(UiMessage("login-provider.problem.team-needs-groups"))
            if (teamGroup.isBlank()) add(UiMessage("login-provider.problem.team-group-missing"))
        }
        if (teamGroup.trim().length > MAX_ADDRESS) add(tooLong(FIELD_TEAM_GROUP, MAX_ADDRESS))
    }

    private fun mappingProblems(): List<UiMessage> = buildList {
        val lines = mappingLines()
        if (lines.isNotEmpty() && groupsClaim.isBlank()) add(UiMessage("login-provider.problem.mapping-needs-groups"))
        lines.filter { parseMapping(it) == null }
            .forEach { add(UiMessage("login-provider.problem.mapping-form", it)) }
        mappings().groupBy { it.group }.filter { it.value.size > 1 }.keys
            .forEach { add(UiMessage("login-provider.problem.mapping-duplicate", it)) }
        mappings().filter { it.group.length > MAX_ADDRESS }
            .forEach { add(UiMessage("login-provider.problem.mapping-group-too-long", it.group.take(MAX_SHOWN_GROUP))) }
    }

    private fun MutableList<UiMessage>.requireAddress(field: String, value: String, required: Boolean) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            if (required) add(missing(field))
            return
        }
        if (trimmed.length > MAX_ADDRESS || !isWebAddress(trimmed)) add(UiMessage("login-provider.problem.address", UiMessage(field)))
    }

    private fun missing(field: String) = UiMessage("login-provider.problem.missing", UiMessage(field))

    private fun tooLong(field: String, max: Int) = UiMessage("login-provider.problem.too-long", UiMessage(field), max)

    /** `group = tool group`; split at the last `=`, so a group name may contain one. */
    private fun parseMapping(line: String): Mapping? {
        val at = line.lastIndexOf('=')
        if (at < 0) return null
        return Mapping(line.substring(0, at).trim(), line.substring(at + 1).trim()).takeIf { it.group.isNotEmpty() && it.toolGroup.isNotEmpty() }
    }

    private fun mappingLines(): List<String> = groupMappings.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun filled(value: String): String? = value.trim().takeIf { it.isNotEmpty() }

    private fun address(value: String): String? = filled(value)?.trimEnd('/')

    /** Never prints the secret. */
    override fun toString(): String = "LoginProviderForm($name)"

    companion object {
        const val DEFAULT_OIDC_SCOPES = "openid profile email"
        const val DEFAULT_OIDC_NAME_CLAIM = "preferred_username"
        const val DEFAULT_OIDC_EMAIL_CLAIM = "email"
        private const val MAX_NAME = 60
        private const val MAX_ADDRESS = 255
        private const val MAX_SHOWN_GROUP = 20
        private val CLAIM = Regex("[A-Za-z0-9._:/-]{1,128}")
        private val SCOPE = Regex("[A-Za-z0-9._:/-]{1,128}")

        // Names of the fields in problems; the same texts label the form fields
        private const val FIELD_NAME = "login-provider.field.name"
        private const val FIELD_CLIENT_ID = "login-provider.field.client-id"
        private const val FIELD_ISSUER = "login-provider.field.issuer"
        private const val FIELD_DISCOVERY = "login-provider.field.discovery"
        private const val FIELD_AUTHORIZATION = "login-provider.field.authorization"
        private const val FIELD_TOKEN = "login-provider.field.token"
        private const val FIELD_USER_INFO = "login-provider.field.user-info"
        private const val FIELD_SUBJECT = "login-provider.field.subject"
        private const val FIELD_NAME_CLAIM = "login-provider.field.name-claim"
        private const val FIELD_EMAIL_CLAIM = "login-provider.field.email-claim"
        private const val FIELD_GROUPS_CLAIM = "login-provider.field.groups-claim"
        private const val FIELD_SCOPES = "login-provider.field.scopes"
        private const val FIELD_TEAM_GROUP = "login-provider.field.team-group"

        fun isWebAddress(value: String): Boolean {
            val uri = runCatching { URI(value) }.getOrNull() ?: return false
            return uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null
        }

        fun of(provider: LoginProvider, mappings: List<LoginProviderGroup>) = LoginProviderForm(
            name = provider.name,
            kind = provider.kind,
            enabled = provider.enabled,
            sortOrder = provider.sortOrder,
            clientId = provider.clientId,
            issuerUri = provider.issuerUri.orEmpty(),
            discoveryUri = provider.discoveryUri.orEmpty(),
            authorizationUri = provider.authorizationUri.orEmpty(),
            tokenUri = provider.tokenUri.orEmpty(),
            userInfoUri = provider.userInfoUri.orEmpty(),
            scopes = provider.scopes,
            subjectClaim = if (provider.kind == LoginProviderKind.OIDC) "" else provider.subjectClaim,
            nameClaim = provider.nameClaim.orEmpty(),
            emailClaim = provider.emailClaim.orEmpty(),
            groupsClaim = provider.groupsClaim.orEmpty(),
            pkce = provider.pkce,
            teamSource = provider.teamSource,
            teamGroup = provider.teamGroup.orEmpty(),
            groupMappings = mappings.joinToString("\n") { "${it.groupName} = ${it.toolGroup.name}" },
        )

        /** Defaults of a new provider: enabled, PKCE on. */
        fun new() = LoginProviderForm(enabled = true, pkce = true)
    }
}
