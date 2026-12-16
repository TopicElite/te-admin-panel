package de.topicelite.admin_panel.driver.handler

import jakarta.servlet.http.HttpServletRequest
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import kotlin.test.Test
import kotlin.test.assertEquals

/** The error log names the method the client sent (blackbox run 15.12.2026, P-004: a failed POST was logged as GET). */
class OriginalMethodFilterTest {

    @Test
    fun `the method of the request is kept for the error dispatch`() {
        val request = MockHttpServletRequest("POST", "/import/file/upload")
        OriginalMethodFilter().doFilter(request, MockHttpServletResponse(), MockFilterChain())
        request.method = "GET" // what the error dispatch may report
        assertEquals("POST", OriginalMethodFilter.of(request))
    }

    @Test
    fun `without the filter the request's own method is used`() {
        val request: HttpServletRequest = MockHttpServletRequest("DELETE", "/x")
        assertEquals("DELETE", OriginalMethodFilter.of(request))
    }
}
