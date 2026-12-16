package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.TestMessages
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrandingSettingsTest {

    @Test
    fun `contrast follows WCAG`() {
        assertEquals(21.0, HexColor.of("#000000").contrastTo(HexColor.of("#ffffff")), 0.001)
        assertEquals(4.54, HexColor.of("#767676").contrastTo(HexColor.of("#FFFFFF")), 0.01)
        assertEquals(1.0, HexColor.of("#123456").contrastTo(HexColor.of("#123456")), 0.001)
    }

    @Test
    fun `only six digit colors are colors`() {
        listOf("", "#fff", "red", "#12345g", "#1234567", "#123456; } body { display: none").forEach {
            assertThrows<IllegalArgumentException>(it) { HexColor.of(it) }
            assertTrue(BrandingSettings.ACCENT.parse(it).isFailure, it)
        }
    }

    @Test
    fun `accent colors without enough contrast are rejected with a reason`() {
        val marker = TestMessages.germanProblem(BrandingSettings.ACCENT.parse("#333333").exceptionOrNull())
        assertContains(marker, "hellere")
        val solid = BrandingSettings.ACCENT_SOLID.parse("#9fb0c6").exceptionOrNull()
        assertContains(TestMessages.germanProblem(solid), "4,5:1")
        assertContains(TestMessages.english((solid as InvalidSettingValue).userMessage), "4.5:1")
    }

    @Test
    fun `defaults and the choosable accents pass their own contrast rules`() {
        val markers = listOf("#9fb0c6", "#ff2d2d", "#60a5fa", "#4ade80", "#c084fc", "#fb923c", "#2dd4bf", "#f472b6", "#fbbf24")
        val solids = listOf("#566a84", "#d62626", "#4170aa", "#297c48", "#865cb0", "#a15d26", "#1a7b6f", "#ab507f", "#8a6914")
        markers.forEach { assertNull(AccentContrast.markerProblem(HexColor.of(it)), it) }
        solids.forEach { assertNull(AccentContrast.solidProblem(HexColor.of(it)), it) }
        assertEquals(markers.first(), BrandingSettings.ACCENT.default.toString())
        assertEquals(solids.first(), BrandingSettings.ACCENT_SOLID.default.toString())
    }

    @Test
    fun `only complete web addresses become links`() {
        listOf("https://example.com/imprint", "http://example.com", "HTTPS://example.com/a?b=c#d").forEach {
            assertNull(WebUrl.problem(it), it)
        }
        listOf(
            "javascript:alert(1)", "data:text/html,x", "//example.com", "/imprint", "example.com", "https://", "https:example.com",
            "ftp://example.com", "https://user:pw@example.com", "https://exa mple.com", "https://example.com/\" onclick=\"x",
            "https://example.com/" + "x".repeat(500),
        ).forEach {
            assertNotNull(WebUrl.problem(it), it)
        }
    }

    @Test
    fun `stored files are plain names`() {
        assertTrue(BrandingSettings.FAVICON.parse("favicon-0123456789abcdef.png").isSuccess)
        listOf("../favicon-0123456789abcdef.png", "favicon.png", "favicon-0123456789abcdef.png/..").forEach {
            assertTrue(BrandingSettings.FAVICON.parse(it).isFailure, it)
        }
    }
}
