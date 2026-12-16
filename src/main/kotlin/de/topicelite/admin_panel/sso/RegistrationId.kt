package de.topicelite.admin_panel.sso

/**
 * The registration ID of a login provider (`keycloak`, `firmen-sso`; Discord's own is `discord`): Spring Security's
 * name for the provider in `/oauth2/authorization/{id}` and the callback address, fixed once the provider exists.
 * A type of its own so that it cannot be mixed up with the provider's name or a subject on the way from the
 * login handler and the settings pages into the services.
 *
 * Starts where an ID enters the panel: controllers and the login handler read it as text and call [parse] or
 * [orNull]. Entity columns, templates, the Spring Security interfaces and the authentication in the session keep
 * the plain text ([LoginProvider.registrationId], [toString]); a value class getter would carry a renamed JVM name
 * that Thymeleaf, Jackson and Hibernate do not see. In [PendingLink] the field itself stays a `String` on the JVM,
 * so the serialised session is the same as before.
 */
@JvmInline
value class RegistrationId(val value: String) {
    init {
        require(isValid(value)) { "Not a registration ID: $value" }
    }

    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 32
        private val PATTERN = Regex("[a-z0-9][a-z0-9-]{0,${MAX_LENGTH - 1}}")

        /** Lower case letters, digits and `-`, not starting with `-`, at most [MAX_LENGTH]: what `Slugs.free` makes. */
        fun isValid(text: String?): Boolean = text != null && PATTERN.matches(text)

        /** An ID as typed in a settings address: trimmed and in lower case; `null` for anything that cannot be one. */
        fun parse(raw: String?): RegistrationId? = raw?.trim()?.lowercase()?.takeIf(::isValid)?.let(::RegistrationId)

        /** Only the exact spelling: IDs Spring Security hands over and links the panel built itself. */
        fun orNull(text: String?): RegistrationId? = text?.takeIf(::isValid)?.let(::RegistrationId)

        /** The ID of a stored provider; every stored ID came from `LoginProviderService.create`, so it is always valid. */
        fun of(provider: LoginProvider): RegistrationId = RegistrationId(provider.registrationId)
    }
}
