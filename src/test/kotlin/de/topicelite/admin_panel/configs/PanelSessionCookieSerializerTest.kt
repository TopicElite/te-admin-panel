package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.settings.SettingsService
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.support.StaticListableBeanFactory
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockServletContext
import org.springframework.session.web.http.CookieSerializer
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Each installation its own session cookie; the old `SESSION` cookie still signs in after an update. */
class PanelSessionCookieSerializerTest {

    /** Serializer with a name from `server.servlet.session.cookie.name` and no panel database behind it. */
    private fun serializer(name: String?, maxAge: Int = 86400, panelName: String = ""): PanelSessionCookieSerializer {
        val context = MockServletContext().apply {
            name?.let { sessionCookieConfig.name = it }
            sessionCookieConfig.maxAge = maxAge
        }
        return PanelSessionCookieSerializer(StaticListableBeanFactory().getBeanProvider(SettingsService::class.java), panelName)
            .apply { setServletContext(context) }
    }

    private fun encoded(id: String) = Base64.getEncoder().encodeToString(id.toByteArray())

    @Test
    fun `generated names are valid cookie names and differ per installation`() {
        val a = SessionCookieName.generate()
        val b = SessionCookieName.generate()
        assertTrue(Regex("TE_SESSION_[0-9a-f]{8}").matches(a), a)
        assertNotEquals(a, b)
        assertEquals(null, SessionCookieName.NAME.validate(a))
    }

    @Test
    fun `writes the configured name with the configured max-age`() {
        val response = MockHttpServletResponse()
        serializer("TE_SESSION_test").writeCookieValue(CookieSerializer.CookieValue(MockHttpServletRequest(), response, "abc"))
        val header = response.getHeader("Set-Cookie").orEmpty()
        assertTrue(header.startsWith("TE_SESSION_test=${encoded("abc")}"), header)
        assertTrue(header.contains("Max-Age=86400"), header)
        assertTrue(header.contains("HttpOnly"), header)
    }

    @Test
    fun `reads its own cookie before the old SESSION cookie`() {
        val request = MockHttpServletRequest().apply {
            setCookies(Cookie("SESSION", encoded("old")), Cookie("TE_SESSION_test", encoded("new")))
        }
        assertEquals(listOf("new"), serializer("TE_SESSION_test").readCookieValues(request))
    }

    @Test
    fun `without its own cookie the old SESSION cookie still counts`() {
        val request = MockHttpServletRequest().apply { setCookies(Cookie("SESSION", encoded("old"))) }
        assertEquals(listOf("old"), serializer("TE_SESSION_test").readCookieValues(request))
    }

    @Test
    fun `the cookie of another installation does not count`() {
        val request = MockHttpServletRequest().apply { setCookies(Cookie("TE_SESSION_other", encoded("x"))) }
        assertEquals(emptyList(), serializer("TE_SESSION_test").readCookieValues(request))
    }

    @Test
    fun `PANEL_SESSION_COOKIE names the cookie, the servlet property still wins`() {
        assertEquals("TE_PANEL_A", serializer(null, panelName = "TE_PANEL_A").name())
        assertEquals("TE_SESSION_test", serializer("TE_SESSION_test", panelName = "TE_PANEL_A").name())
    }

    @Test
    fun `without a reachable panel database the old name is used for now`() {
        assertEquals(SessionCookieName.LEGACY, serializer(null).name())
    }
}
