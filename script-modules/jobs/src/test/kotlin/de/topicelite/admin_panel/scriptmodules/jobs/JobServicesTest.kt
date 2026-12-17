package de.topicelite.admin_panel.scriptmodules.jobs

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JobServicesTest {

    @Test
    fun `blips - one per line, comma or space, title optional`() {
        val (blips, bad) = JobServices.parseBlips("428.0, -981.5, Mission Row\n\n  1,5 2,5\n-10 20")
        assertNull(bad)
        assertEquals(3, blips.size)
        assertEquals(JobServiceBlip(428.0, -981.5, "Mission Row"), blips[0])
        assertEquals(JobServiceBlip(1.5, 2.5, ""), blips[1])
        assertEquals(JobServiceBlip(-10.0, 20.0, ""), blips[2])
    }

    @Test
    fun `blips - bad line, off the map or too many give the line number`() {
        assertEquals(2, JobServices.parseBlips("1, 2\nnot a blip").second)
        assertEquals(1, JobServices.parseBlips("99999, 1").second)
        val many = (1..JobServices.MAX_BLIPS + 1).joinToString("\n") { "$it, $it" }
        assertEquals(JobServices.MAX_BLIPS + 1, JobServices.parseBlips(many).second)
    }

    @Test
    fun `blips - title is cut and the text area shows them again`() {
        val (blips, _) = JobServices.parseBlips("1, 2, " + "x".repeat(100))
        assertEquals(JobServices.MAX_TITLE, blips[0].title.length)
        assertEquals("1.00, 2.00\n3.50, -4.00, A", JobServices(blips = listOf(JobServiceBlip(1.0, 2.0), JobServiceBlip(3.5, -4.0, "A"))).blipsText)
    }

    @Test
    fun `logo - https only, no spaces, bounded length`() {
        assertTrue(JobServices.isLogoLink("https://cdn.example.org/lspd.png"))
        assertTrue(JobServices.isLogoLink("https://cdn.example.org/a.png?size=64"))
        assertFalse(JobServices.isLogoLink("http://cdn.example.org/lspd.png"))
        assertFalse(JobServices.isLogoLink("javascript:alert(1)"))
        assertFalse(JobServices.isLogoLink("data:image/png;base64,AAAA"))
        assertFalse(JobServices.isLogoLink("https://cdn.example.org/a b.png"))
        assertFalse(JobServices.isLogoLink("https://"))
        assertFalse(JobServices.isLogoLink("https://evil.example\"onerror=x/"))
        assertFalse(JobServices.isLogoLink("https://cdn.example.org/" + "x".repeat(JobServices.MAX_LOGO)))
    }

    @Test
    fun `flags - three-way select, default means the config value`() {
        assertEquals(true, JobServices.parseFlag("yes"))
        assertEquals(false, JobServices.parseFlag("no"))
        assertNull(JobServices.parseFlag("default"))
        assertNull(JobServices.parseFlag(null))
        assertNull(JobServices.parseFlag("true"))
        for (v in listOf(true, false, null)) assertEquals(v, JobServices.parseFlag(JobServices.flagValue(v)))
        assertEquals(
            mapOf("top" to "yes", "shop" to "no", "menu" to "default", "autoDuty" to "default"),
            JobServices(top = true, shop = false).flags,
        )
    }
}
