package de.topicelite.admin_panel.gameserver

/**
 * The key of a [GameServer] (`live`, `mein-server-2`): fixed once the server exists, used in URLs, API paths,
 * settings and the `known_hosts` file. A type of its own so that a server key cannot be mixed up with its name,
 * a module key or another text on the way through the services.
 *
 * Starts where a key enters the panel: controllers read the request parameter as text and call [parse]. Entity
 * column, templates, JSON and logs keep the plain text ([GameServer.key], [toString]); a value class getter would
 * carry a renamed JVM name that Thymeleaf, Jackson and Hibernate do not see.
 */
@JvmInline
value class ServerKey(val value: String) {
    init {
        require(isValid(value)) { "Not a server key: $value" }
    }

    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 32
        private val PATTERN = Regex("[a-z0-9][a-z0-9-]{0,${MAX_LENGTH - 1}}")

        /** Lower case letters, digits and `-`, not starting with `-`, at most [MAX_LENGTH]: what `Slugs.free` makes. */
        fun isValid(text: String?): Boolean = text != null && PATTERN.matches(text)

        /** A key as it arrives in a request: trimmed and in lower case; `null` for anything that cannot be one. */
        fun parse(raw: String?): ServerKey? = raw?.trim()?.lowercase()?.takeIf(::isValid)?.let(::ServerKey)

        /** Like [parse], but only the exact spelling counts (choices the panel offered itself). */
        fun orNull(text: String?): ServerKey? = text?.takeIf(::isValid)?.let(::ServerKey)
    }
}

/** The key of a stored server; every stored key came from `GameServerService.create`, so it is always valid. */
val GameServer.serverKey: ServerKey get() = ServerKey(key)
