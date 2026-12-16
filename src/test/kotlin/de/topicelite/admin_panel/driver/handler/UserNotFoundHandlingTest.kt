package de.topicelite.admin_panel.driver.handler

import org.junit.jupiter.api.Test
import org.springframework.http.ResponseEntity
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.method.HandlerMethod
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** An unknown player: pages go to the player list with its banner, data answers become a 404 error page. */
class UserNotFoundHandlingTest {

    private val handler = GlobalExceptionHandler()

    /** Handler methods for the [HandlerMethod]s below. */
    class Routes {
        fun page(): String = "user/fivem-chars"

        fun transcript(): ResponseEntity<String> = ResponseEntity.ok("")

        @ResponseBody
        fun json(): Map<String, Any> = emptyMap()
    }

    @Test
    fun `a page redirects to the player list with the banner`() {
        val response = MockHttpServletResponse()
        val answer = handler.handleUserNotFound(request("/user/123/fivem-chars"), response, route("page"))
        assertEquals("redirect:/users?errorUserNotFound", answer.viewName)
        assertEquals(200, response.status)
    }

    @Test
    fun `a page without a known handler redirects as well`() {
        val answer = handler.handleUserNotFound(request("/user/123/fivem-chars/1"), MockHttpServletResponse(), null)
        assertEquals("redirect:/users?errorUserNotFound", answer.viewName)
    }

    @Test
    fun `the ticket transcript answers 404`() {
        val response = MockHttpServletResponse()
        val answer = handler.handleUserNotFound(request("/user/123/ticket/5/transcript"), response, route("transcript"))
        assertEquals(404, response.status)
        assertNull(answer.viewName, "the container shows the error page")
    }

    @Test
    fun `response bodies and api paths answer 404`() {
        val body = MockHttpServletResponse()
        handler.handleUserNotFound(request("/user/123/data"), body, route("json"))
        assertEquals(404, body.status)

        val api = MockHttpServletResponse()
        handler.handleUserNotFound(request("/api/users/123"), api, route("page"))
        assertEquals(404, api.status)
    }

    private fun request(path: String) = MockHttpServletRequest("GET", path)

    private fun route(name: String) = HandlerMethod(Routes(), Routes::class.java.getDeclaredMethod(name))
}
