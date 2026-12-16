package de.topicelite.admin_panel.driver.handler

import org.junit.jupiter.api.Test
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.security.web.csrf.InvalidCsrfTokenException
import org.springframework.security.web.csrf.MissingCsrfTokenException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A lost session (CSRF token without its session, nobody signed in) is no "no access" (ERR-001). */
class SecurityAccessDeniedHandlerTest {

    @Test
    fun `a missing or stale CSRF token is a lost session, also for a signed-in user`() {
        assertTrue(SecurityAccessDeniedHandler.sessionLost(MissingCsrfTokenException("x"), anonymous = false))
        val token = DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "a")
        assertTrue(SecurityAccessDeniedHandler.sessionLost(InvalidCsrfTokenException(token, "b"), anonymous = false))
    }

    @Test
    fun `an anonymous request is a lost session, a signed-in one without the right is not`() {
        assertTrue(SecurityAccessDeniedHandler.sessionLost(AccessDeniedException("x"), anonymous = true))
        assertFalse(SecurityAccessDeniedHandler.sessionLost(AccessDeniedException("x"), anonymous = false))
    }

    @Test
    fun `where each case goes`() {
        assertEquals("/no-access", SecurityAccessDeniedHandler.target("/users", sessionLost = false))
        assertEquals("/no-access?reason=session", SecurityAccessDeniedHandler.target("/users", sessionLost = true))
        assertEquals("/setup?sessionLost", SecurityAccessDeniedHandler.target("/setup/code", sessionLost = true))
        assertEquals("/setup?sessionLost", SecurityAccessDeniedHandler.target("/setup", sessionLost = true))
        assertEquals("/no-access?reason=session", SecurityAccessDeniedHandler.target("/setupx", sessionLost = true))
    }
}
