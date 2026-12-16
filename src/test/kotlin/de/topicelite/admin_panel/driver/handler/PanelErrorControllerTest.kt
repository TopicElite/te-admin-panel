package de.topicelite.admin_panel.driver.handler

import jakarta.servlet.RequestDispatcher
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.boot.webmvc.error.ErrorAttributes
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.servlet.View
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import java.util.Locale
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The parts of [PanelErrorController] a running server cannot show: the fallback page and the JSON/HTML switch. */
class PanelErrorControllerTest {

    private val errorAttributes: ErrorAttributes = mock(ErrorAttributes::class.java)
    private val views: ThymeleafViewResolver = mock(ThymeleafViewResolver::class.java)
    private val controller = PanelErrorController(errorAttributes, views)

    @Test
    fun `an error page that fails itself is replaced by the static page in both languages`() {
        val broken = mock(View::class.java)
        doThrow(IllegalStateException("database gone")).`when`(broken).render(any(), any(), any())
        `when`(views.resolveViewName(anyString(), any())).thenReturn(broken)
        val request = errorRequest(500, "/dashboard", accept = "text/html")
        val response = MockHttpServletResponse()

        val page = controller.error(request, response, Locale.ENGLISH)
        assertNotNull(page)
        val view = assertNotNull(page.view)
        view.render(page.model, request, response)

        val html = response.contentAsString
        assertEquals(500, response.status)
        assertContains(html, "data-panel-error")
        assertContains(html, "Something went wrong")
        assertContains(html, "Es ist ein Fehler aufgetreten")
        assertContains(html, Regex("<code>[A-Z2-9]{8}</code>"))
        assertFalse(html.contains("database gone"))
        assertFalse(html.contains("<script"), "the fallback needs no nonce")
    }

    @Test
    fun `api paths answer JSON whatever the client accepts`() {
        val response = MockHttpServletResponse()
        val page = controller.error(errorRequest(404, "/api/v1/unknown", accept = "text/html"), response, Locale.ENGLISH)
        assertNull(page)
        assertEquals(404, response.status)
        assertContains(response.contentType.orEmpty(), "application/json")
        assertContains(response.contentAsString, "\"path\":\"/api/v1/unknown\"")
    }

    @Test
    fun `a browser page gets the CSP of its nonce, also without the header filter`() {
        val response = MockHttpServletResponse()
        val request = errorRequest(404, "/missing", accept = "text/html")
        val page = controller.error(request, response, Locale.ENGLISH)
        assertNotNull(page)
        val nonce = request.getAttribute("cspNonce") as String
        assertContains(response.getHeader("Content-Security-Policy").orEmpty(), "'nonce-$nonce'")
        assertNull(page.model["errorId"], "a 404 gets no error ID")
    }

    @Test
    fun `calling error directly is an unknown address, not a 500`() {
        val response = MockHttpServletResponse()
        val request = MockHttpServletRequest("GET", "/error").apply { addHeader("Accept", "text/html") }
        val page = controller.error(request, response, Locale.ENGLISH)
        assertNotNull(page)
        assertEquals(404, response.status)
        assertEquals(404, page.model["status"])
        assertNull(page.model["errorId"], "nothing failed, nothing to find in the log")

        val json = MockHttpServletResponse()
        assertNull(controller.error(MockHttpServletRequest("GET", "/error"), json, Locale.ENGLISH))
        assertEquals(404, json.status)
        assertContains(json.contentAsString, "\"status\":404")
    }

    @Test
    fun `a rate limit page knows how long to wait`() {
        val response = MockHttpServletResponse().apply { setHeader("Retry-After", "42") }
        val page = controller.error(errorRequest(429, "/setup", accept = "text/html"), response, Locale.ENGLISH)
        assertNotNull(page)
        assertEquals(429, response.status)
        assertEquals(42L, page.model["retryAfter"])
        assertNotNull(page.model["errorId"])

        val withoutHeader = controller.error(errorRequest(429, "/setup", accept = "text/html"), MockHttpServletResponse(), Locale.ENGLISH)
        assertNull(assertNotNull(withoutHeader).model["retryAfter"])
    }

    @Test
    fun `error IDs are short and unambiguous`() {
        val ids = List(200) { PanelErrorController.newErrorId() }
        assertTrue(ids.all { it.matches(Regex("[A-HJ-NP-Z2-9]{8}")) })
        assertTrue(ids.toSet().size > 190)
    }

    private fun errorRequest(status: Int, path: String, accept: String) = MockHttpServletRequest("GET", "/error").apply {
        setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status)
        setAttribute(RequestDispatcher.ERROR_REQUEST_URI, path)
        addHeader("Accept", accept)
    }
}
