package de.topicelite.admin_panel.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiscordWebMarkdownTest {

    @Test
    fun `HTML wird immer escaped`() {
        val html = DiscordWebMarkdown.toHtml("<script>alert(1)</script> **<img src=x onerror=alert(1)>**")
        assertFalse(html.contains("<script"))
        assertFalse(html.contains("<img"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("<strong>&lt;img"))
    }

    @Test
    fun `Changelog-Aufbau wird umgesetzt`() {
        val html = DiscordWebMarkdown.toHtml(
            "### 🖥️ Skripts\n- 🆕 Neues **Housing**\n- 🔧 Fix\n-# Example RP | Dev-Team | ||<@&1373034550799761529>||"
        )
        assertEquals(
            "<h4>🖥️ Skripts</h4><ul><li>🆕 Neues <strong>Housing</strong></li><li>🔧 Fix</li></ul><p class=\"cl-sub\">Example RP | Dev-Team |</p>",
            html,
        )
    }

    @Test
    fun `Links werden zu Text, Emojis und Mentions fallen weg`() {
        val html = DiscordWebMarkdown.toHtml("Siehe [hier](https://evil.example/x) <:bl:123> <@42> <t:1700000000:f>")
        assertEquals("<p>Siehe hier</p>", html)
        assertFalse(html.contains("href"))
    }

    @Test
    fun `Klartext ohne Auszeichnung`() {
        assertEquals("Changelog 15.11.2026 / 13 Uhr", DiscordWebMarkdown.toPlain("# Changelog 15.11.2026 / 13 Uhr"))
    }
}
