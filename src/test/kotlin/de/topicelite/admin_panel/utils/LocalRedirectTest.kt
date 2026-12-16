package de.topicelite.admin_panel.utils

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalRedirectTest {

    @Test
    fun `a saved absolute address keeps only path and query`() {
        assertEquals("/user/1/view?tab=bans", LocalRedirect.pathOf("https://panel.example/user/1/view?tab=bans"))
        assertEquals("/dashboard", LocalRedirect.pathOf("http://evil.example:8080/dashboard"))
        assertEquals("/fivem/economy", LocalRedirect.pathOf("/fivem/economy"))
        assertEquals("/a%2Fb?x=%20y", LocalRedirect.pathOf("https://panel.example/a%2Fb?x=%20y#frag"))
    }

    @Test
    fun `targets without a safe local path are refused`() {
        listOf(
            null, "", " ", "https://evil.example", "https://evil.example?x=1", "/\\evil.example",
            "\\\\evil.example", "javascript:alert(1)", "dashboard",
            "/x\r\nLocation: https://evil.example", "/x\u0000", "http://[broken",
        ).forEach { assertNull(LocalRedirect.pathOf(it), it.toString()) }
    }

    @Test
    fun `protocol-relative addresses never come out as such`() {
        listOf("//evil.example/x", "///evil.example", "////evil.example", "https://panel.example//evil.example").forEach {
            val path = LocalRedirect.pathOf(it)
            assertTrue(path == null || (path.startsWith("/") && !path.startsWith("//")), "$it -> $path")
        }
        assertEquals("/x", LocalRedirect.pathOf("//evil.example/x"), "the host is dropped, the path stays")
    }
}
