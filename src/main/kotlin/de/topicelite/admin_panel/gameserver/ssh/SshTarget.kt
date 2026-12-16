package de.topicelite.admin_panel.gameserver.ssh

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * Where and as whom to connect. [alias] names the server in its own `known_hosts`, independent of
 * host and port. Values that could be taken for an ssh option or split into two are rejected here.
 */
data class SshTarget(
    val alias: String,
    val host: String,
    val port: Int,
    val user: String,
    val keyPath: String,
    val hostKeys: List<HostKey>,
) {
    init {
        problem(host, port, user, keyPath)?.let { throw IllegalArgumentException("Invalid SSH target: ${it.key}") }
        require(ALIAS.matches(alias)) { "Invalid alias '$alias'" }
    }

    companion object {
        private val ALIAS = Regex("^[a-z0-9][a-z0-9-]*$")
        private val HOST = Regex("^[A-Za-z0-9](?:[A-Za-z0-9.:_-]{0,252}[A-Za-z0-9])?$")
        private val USER = Regex("^[A-Za-z_][A-Za-z0-9_.-]{0,62}$")
        private val KEY_PATH = Regex("^(?:/|[A-Za-z]:[/\\\\])[^\\s\"'%`$]+$")

        /** Host name, IPv4 or IPv6 address, nothing that could carry options. */
        fun isHost(host: String): Boolean = HOST.matches(host)

        /** Message for the user (`server.problem.ssh-*`), `null` when everything is fine. */
        fun problem(host: String, port: Int, user: String, keyPath: String): UiMessage? = when {
            !isHost(host) -> UiMessage("server.problem.ssh-host")
            port !in 1..65535 -> UiMessage("server.problem.ssh-port")
            !USER.matches(user) -> UiMessage("server.problem.ssh-user")
            !KEY_PATH.matches(keyPath) -> UiMessage("server.problem.ssh-key")
            else -> null
        }
    }
}
