package de.topicelite.admin_panel.gameschema

import java.util.Base64

/**
 * The key of one character in the game database, as the framework writes it (`character.id` of the mapping):
 * `char1:1a2b…` with ESX multicharacter, the license hash without it, the `citizenid` with QBCore/Qbox. The panel
 * compares and stores it as text; what is inside (slot, license) only the server's [CharacterIdFormat] knows, asked
 * through [CharacterIds]. The character pages address a character by [urlToken] (`/fivem/character/{token}/view`,
 * [CharacterLinks]).
 *
 * A type of its own so that a character key cannot be mixed up with a license, a Discord id or a name on the way
 * through the services. It starts where a key enters: a controller ([fromUrlToken], [orNull]), a game database row
 * or a stored panel row ([parse], [orNull]). SQL parameters, entity columns, JSON, templates and the bridge keep
 * the plain text ([value]); a value class getter would carry a renamed JVM name that Thymeleaf, Jackson and
 * Hibernate do not see.
 */
@JvmInline
value class CharacterId(val value: String) {
    init {
        require(isValid(value)) { "Ungültige Charakter-Kennung" }
    }

    /**
     * The key as one URL path segment. Keys made of letters, digits, `_`, `-` and `:` (every form above) stay
     * readable; anything else becomes `~` plus Base64url, so no key can add a path segment, a dot segment or a
     * query to the URL.
     */
    val urlToken: String
        get() = if (PLAIN_TOKEN.matches(value)) value
        else ENCODED_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))

    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 64
        private const val ENCODED_PREFIX = "~"
        private val PLAIN_TOKEN = Regex("^[A-Za-z0-9_:-]{1,$MAX_LENGTH}$")
        private val ENCODED_TOKEN = Regex("^~[A-Za-z0-9_-]{1,100}$")

        /** Not blank and at most [MAX_LENGTH] characters; what is inside only the server's format knows. */
        fun isValid(text: String?): Boolean = text != null && text.isNotBlank() && text.length <= MAX_LENGTH

        /** `null` for blank or overlong values, so a broken row never throws. Trims. */
        fun parse(raw: String?): CharacterId? = raw?.trim()?.takeIf(::isValid)?.let(::CharacterId)

        /**
         * Like [parse], but the exact spelling counts: for texts the panel used as they were before (a key read
         * back from its own rows or a form field that was checked already), so the same rows are hit.
         */
        fun orNull(text: String?): CharacterId? = text?.takeIf(::isValid)?.let(::CharacterId)

        /** The key behind a [urlToken]; `null` for anything that is not one. */
        fun fromUrlToken(token: String?): CharacterId? = when {
            token == null -> null
            PLAIN_TOKEN.matches(token) -> CharacterId(token)
            ENCODED_TOKEN.matches(token) -> runCatching {
                String(Base64.getUrlDecoder().decode(token.substring(1)), Charsets.UTF_8)
            }.getOrNull()?.takeIf { it.isNotBlank() && it.length <= MAX_LENGTH && it.none(Char::isISOControl) }?.let(::CharacterId)
            else -> null
        }
    }
}

/** Where the character pages live; one place, so templates, redirects and search hits build the same address. */
object CharacterLinks {
    const val BASE = "/fivem/character"

    /** `/fivem/character/<token>`; the pages append `/view`, `/phone`, `/jobs/add` … */
    fun path(id: CharacterId): String = "$BASE/${id.urlToken}"

    fun view(id: CharacterId): String = "${path(id)}/view"

    /** For models that carry the key as text; `null` when it is missing or not a valid key. */
    fun view(identifier: String?): String? = CharacterId.parse(identifier)?.let(::view)
}
