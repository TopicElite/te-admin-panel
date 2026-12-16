package de.topicelite.admin_panel.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Das Ergebnis landet per `th:utext` ungefiltert im DOM. Der wichtigste Test hier ist deshalb
 * nicht, dass Fett funktioniert, sondern dass **nichts** durchkommt, was nicht durchkommen soll.
 */
class ChangelogMarkdownTest {

    private val md = ChangelogMarkdown()

    @Test
    fun `HTML im Changelog-Text wird escaped, nicht ausgefuehrt`() {
        val out = md.toHtml("Achtung <script>alert('x')</script> Ende")
        assertFalse(out.contains("<script"), "Script-Tag darf nicht roh im Ergebnis stehen")
        assertTrue(out.contains("&lt;script&gt;"))
    }

    @Test
    fun `Escaping laeuft VOR dem Einsetzen der Auszeichnungen`() {
        // Sonst liesse sich ueber den Umweg "fett" beliebiges HTML einschleusen.
        val out = md.toHtml("**<img src=x onerror=alert(1)>**")
        assertTrue(out.startsWith("<strong>"))
        assertFalse(out.contains("<img"))
        assertTrue(out.contains("&lt;img"))
    }

    @Test
    fun `fett und kursiv`() {
        assertEquals("<strong>Creator Plus</strong>", md.toHtml("**Creator Plus**"))
        assertEquals("<em>wichtig</em>", md.toHtml("*wichtig*"))
    }

    @Test
    fun `doppelte Sternchen werden nicht von der Kursiv-Regel zerlegt`() {
        val out = md.toHtml("**Creator** und *Plus*")
        assertEquals("<strong>Creator</strong> und <em>Plus</em>", out)
    }

    @Test
    fun `Inline-Code bleibt unangetastet`() {
        // Der Inhalt darf NICHT als Markdown gelesen werden, sonst zerlegt es Konfig-Schnipsel.
        val out = md.toHtml("Setze `server.**test**.value` neu")
        assertTrue(out.contains("<code>server.**test**.value</code>"), out)
    }

    @Test
    fun `Bindestrich-Liste wird zum Aufzaehlungspunkt`() {
        assertEquals("• eins\n• zwei", md.toHtml("- eins\n- zwei"))
    }

    @Test
    fun `Bindestrich mitten im Satz bleibt stehen`() {
        // Nur am Zeilenanfang ist ein "-" eine Aufzaehlung.
        assertEquals("Dev - Prod", md.toHtml("Dev - Prod"))
    }

    @Test
    fun `leerer Text ergibt leeren String`() {
        assertEquals("", md.toHtml(null))
        assertEquals("", md.toHtml("   "))
    }
}
