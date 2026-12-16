package de.topicelite.admin_panel.driver.controllers

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Redirects in controllers start with `/`: a relative `redirect:dashboard` resolves against the current path, so
 * from `/webuser/7/view` it led to `/webuser/7/dashboard`, a 404 instead of the dashboard with its message.
 */
class NoRelativeRedirectTest {

    @Test
    fun `no controller redirects to a relative path`() {
        val found = ROOTS
            .flatMap { File(it).walkTopDown().filter { f -> f.isFile && f.extension == "kt" } }
            .flatMap { file -> file.readLines().mapIndexed { index, line -> Triple(file.path.replace('\\', '/'), index + 1, line) } }
            .filter { (_, _, text) -> RELATIVE.containsMatchIn(text) }
            .map { (path, line, text) -> "$path:$line ${text.trim()}" }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `the pattern tells relative from absolute`() {
        listOf(""""redirect:dashboard?NoPermissionWebUser"""", """sendRedirect("webusers")""", """RedirectView("x")""")
            .forEach { assertTrue(RELATIVE.containsMatchIn(it), it) }
        listOf(""""redirect:/dashboard"""", """"redirect:${'$'}BASE"""", """sendRedirect("/login")""")
            .forEach { assertTrue(!RELATIVE.containsMatchIn(it), it) }
    }

    private companion object {
        val ROOTS = listOf("src/main/kotlin", "script-modules")
        val RELATIVE = Regex(""""redirect:[A-Za-z]|sendRedirect\("[A-Za-z]|RedirectView\("[A-Za-z]""")
    }
}
