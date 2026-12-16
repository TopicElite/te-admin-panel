package de.topicelite.admin_panel.sso

/**
 * What the panel takes from a provider's user: the stable [subject], a [name] and [email] for display
 * and the [groups] for team membership and tool groups. Read from the attributes of the OAuth2 user
 * (OIDC: ID token plus user info) with the field names of the [LoginProvider].
 */
data class SsoProfile(
    val subject: String,
    val name: String?,
    val email: String?,
    val groups: List<String>,
) {
    companion object {
        private const val MAX_SUBJECT = 255

        /** `null` when the subject is missing, empty or too long for `user_login_identity`. */
        fun of(provider: LoginProvider, attributes: Map<String, Any?>): SsoProfile? {
            val subject = ClaimPath.text(attributes, provider.subjectClaim)?.takeIf { it.length <= MAX_SUBJECT } ?: return null
            return SsoProfile(
                subject = subject,
                name = provider.nameClaim?.let { ClaimPath.text(attributes, it) },
                email = provider.emailClaim?.let { ClaimPath.text(attributes, it) },
                groups = provider.groupsClaim?.let { ClaimPath.list(attributes, it) }.orEmpty(),
            )
        }
    }
}

/**
 * Reads a field from user attributes. A key that exists as written wins (claims such as
 * `https://example.com/groups` contain dots); otherwise dots walk into nested objects and lists,
 * e.g. `data.0.id` for `{"data":[{"id":"1"}]}`.
 */
object ClaimPath {

    fun value(attributes: Map<String, Any?>, path: String): Any? {
        if (attributes.containsKey(path)) return attributes[path]
        return path.split('.').fold(attributes as Any?) { current, segment ->
            when (current) {
                is Map<*, *> -> current[segment]
                is List<*> -> segment.toIntOrNull()?.let { current.getOrNull(it) }
                else -> null
            }
        }
    }

    /** Text or number as text; blank = `null`. */
    fun text(attributes: Map<String, Any?>, path: String): String? = when (val found = value(attributes, path)) {
        is String -> found.trim().takeIf { it.isNotEmpty() }
        is Number, is Boolean -> found.toString()
        else -> null
    }

    /** A list of texts, or a single text; anything else = empty. */
    fun list(attributes: Map<String, Any?>, path: String): List<String> = when (val found = value(attributes, path)) {
        is Collection<*> -> found.mapNotNull { item -> (item as? String ?: (item as? Number)?.toString())?.trim()?.takeIf { it.isNotEmpty() } }
        is String -> listOfNotNull(found.trim().takeIf { it.isNotEmpty() })
        else -> emptyList()
    }

    /** The top-level key Spring Security needs as `userNameAttributeName`: it must exist in the response. */
    fun topLevelKey(path: String): String = if ("://" in path) path else path.substringBefore('.')
}
