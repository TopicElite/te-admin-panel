package de.topicelite.admin_panel.sso

import jakarta.servlet.http.HttpSession
import java.io.Serializable
import java.time.Duration
import java.time.Instant

/**
 * A login through a provider whose identity is not linked yet. Lives in the HTTP session (Spring Session
 * serialises it) until the person logs in with Discord once, at most [TTL]. Holds no tokens.
 */
data class PendingLink(
    val provider: RegistrationId,
    val providerName: String,
    val subject: String,
    val displayName: String?,
    val groups: ArrayList<String>,
    val createdAt: Instant = Instant.now(),
) : Serializable {
    val expired: Boolean get() = createdAt.plus(TTL).isBefore(Instant.now())

    /** Never prints the subject. */
    override fun toString(): String = "PendingLink($provider)"

    companion object {
        private const val serialVersionUID = 1L
        val TTL: Duration = Duration.ofMinutes(10)
        const val SESSION_ATTRIBUTE = "panel.sso.pendingLink"

        /** The pending link of the session; an expired one is removed. */
        fun of(session: HttpSession?): PendingLink? {
            val pending = session?.getAttribute(SESSION_ATTRIBUTE) as? PendingLink ?: return null
            if (pending.expired) {
                session.removeAttribute(SESSION_ATTRIBUTE)
                return null
            }
            return pending
        }

        fun store(session: HttpSession, pending: PendingLink) = session.setAttribute(SESSION_ATTRIBUTE, pending)

        fun clear(session: HttpSession?) = session?.removeAttribute(SESSION_ATTRIBUTE)
    }
}
