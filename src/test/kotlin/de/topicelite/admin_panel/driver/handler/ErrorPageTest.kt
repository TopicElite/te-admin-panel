package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.AdminPanelApplication
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import org.springframework.stereotype.Controller
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mariadb.MariaDBContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A browser never gets a white page: every error status and every exception, also from a template that fails
 * half-way, answers with the panel's error page (layout, CSP nonce, error ID, no stack trace); `/api/` stays JSON.
 * A real server, because only the servlet container dispatches errors to `/error` (MockMvc does not).
 * The panel runs in setup mode here (no login provider): the test routes live under `/setup/`.
 */
@SpringBootTest(
    classes = [AdminPanelApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "panel.base-url=http://localhost:8080",
        // 32 zero bytes, Base64 — test key only
        "panel.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.data-dir=build/tmp/error-page-test",
        "logging.file.name=",
    ],
)
@Import(ErrorPageTest.Routes::class)
@Testcontainers(disabledWithoutDocker = true)
class ErrorPageTest {

    @Autowired
    lateinit var environment: Environment

    private val client: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

    @Test
    fun `an unknown address shows the panel page 404 without an error ID`() {
        val response = browser("/css/does-not-exist.css")
        assertEquals(404, response.statusCode())
        assertPanelErrorPage(response, 404)
        assertFalse(response.body().contains("Error ID"), "a 404 is not a bug, nothing to find in the log")
    }

    @Test
    fun `an exception shows the panel page 500 with an error ID and nothing of the exception`() {
        val response = browser("/setup/error-test/boom")
        assertEquals(500, response.statusCode())
        assertPanelErrorPage(response, 500)
        assertContains(response.body(), Regex("Error ID: [A-Z2-9]{8}"))
        assertFalse(response.body().contains(SECRET_DETAIL), "the exception message stays in the log")
        assertFalse(response.body().contains("IllegalStateException"))
        assertFalse(response.body().contains("at de.topicelite"), "no stack trace")
    }

    @Test
    fun `a template that fails half-way shows the error page and no half page`() {
        val response = browser("/setup/error-test/broken-template")
        assertEquals(500, response.statusCode())
        assertPanelErrorPage(response, 500)
        assertFalse(response.body().contains("PARTIAL-BEFORE-FAILURE"), "nothing of the broken page may reach the browser")
    }

    @Test
    fun `a wrong method shows the panel page 405`() {
        val response = browser("/setup/error-test/post-only")
        assertEquals(405, response.statusCode())
        assertPanelErrorPage(response, 405)
    }

    @Test
    fun `a malformed parameter shows the panel page 400`() {
        val response = browser("/setup/error-test/number?value=abc")
        assertEquals(400, response.statusCode())
        assertPanelErrorPage(response, 400)
    }

    @Test
    fun `api addresses stay JSON even for a browser`() {
        val response = browser("/api/plane/error-test")
        assertTrue(response.statusCode() >= 400)
        assertContains(response.headers().firstValue("Content-Type").orElse(""), "application/json")
        assertContains(response.body(), "\"status\":${response.statusCode()}")
        assertFalse(response.body().contains("data-panel-error"))
    }

    @Test
    fun `clients that do not ask for HTML get JSON as before`() {
        val response = send(HttpRequest.newBuilder(uri("/setup/error-test/boom")).header("Accept", "application/json").GET().build())
        assertEquals(500, response.statusCode())
        assertContains(response.headers().firstValue("Content-Type").orElse(""), "application/json")
        assertFalse(response.body().contains(SECRET_DETAIL))
    }

    private fun assertPanelErrorPage(response: HttpResponse<String>, status: Int) {
        val html = response.body()
        assertFalse(html.contains("Whitelabel Error Page"), "Spring's whitelabel page is off")
        assertFalse(html.contains("Apache Tomcat"), "not the container's error report")
        assertContains(html, "data-panel-error")
        assertContains(html, "data-status=\"$status\"")
        assertContains(html, "Error $status")
        assertContains(html, "/css/main.css", message = "the panel layout, not the fallback page")
        assertContains(response.headers().firstValue("Content-Type").orElse(""), "text/html")
        val csp = response.headers().firstValue("Content-Security-Policy").orElse(null)
        assertNotNull(csp, "error pages carry the CSP")
        val nonce = Regex("'nonce-([^']+)'").find(csp)?.groupValues?.get(1)
        assertNotNull(nonce)
        assertContains(html, "nonce=\"$nonce\"", message = "the inline script uses the nonce of the header")
    }

    private fun browser(path: String): HttpResponse<String> = send(
        HttpRequest.newBuilder(uri(path))
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .GET().build(),
    )

    private fun send(request: HttpRequest): HttpResponse<String> = client.send(request, HttpResponse.BodyHandlers.ofString())

    private fun uri(path: String) = URI("http://localhost:${environment.getProperty("local.server.port")}$path")

    @TestConfiguration
    class Routes {
        @Bean
        fun errorTestController() = ErrorTestController()
    }

    @Controller
    class ErrorTestController {
        @GetMapping("/setup/error-test/boom")
        fun boom(): String = throw IllegalStateException(SECRET_DETAIL)

        @GetMapping("/setup/error-test/broken-template")
        fun brokenTemplate(): String = "error-test/broken"

        @PostMapping("/setup/error-test/post-only")
        fun postOnly(): String = "redirect:/setup"

        @GetMapping("/setup/error-test/number")
        fun number(@RequestParam value: Int): String = "redirect:/setup?value=$value"
    }

    companion object {
        private const val SECRET_DETAIL = "secret-detail-of-the-failure"

        private val db = MariaDBContainer("mariadb:10.6")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            if (!db.isRunning) db.start()
            registry.add("spring.datasource.url", db::getJdbcUrl)
            registry.add("spring.datasource.username", db::getUsername)
            registry.add("spring.datasource.password", db::getPassword)
        }
    }
}
