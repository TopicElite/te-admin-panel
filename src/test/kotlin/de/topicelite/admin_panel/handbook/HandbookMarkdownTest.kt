package de.topicelite.admin_panel.handbook

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HandbookMarkdownTest {

    private class Context(private val rights: Set<String> = emptySet(), private val pages: Set<String> = setOf("players")) : HandbookContext {
        override fun mayRead(token: String) = token.split('&').all { it in rights }
        override fun pageLink(page: String, anchor: String) = if (page in pages) "/docs/$page$anchor" else null
        override fun websiteLink(page: String, anchor: String) = "https://docs.example.com/$page/$anchor"
        override fun admonitionTitle(type: String) = "T-$type"
    }

    private fun render(markdown: String, context: HandbookContext = Context()) = HandbookMarkdown.render(markdown, context)

    @Test
    fun `title is taken out, headings get their anchor`() {
        val page = render("# Players\n\n## Notes { #notes }\n\nText.")
        assertEquals("Players", page.title)
        assertTrue("<h2 id=\"notes\">Notes</h2>" in page.html, page.html)
        assertFalse("{" in page.html)
    }

    @Test
    fun `a section without the right is hidden up to the next heading of its level`() {
        val markdown = """
            # P

            ## Open { #open }

            visible

            ## Closed { #closed data-rights="canA canB" }

            secret

            ### Inside { #inside }

            also secret

            ## Again { #again }

            back
        """.trimIndent()
        val hidden = render(markdown).html
        assertFalse("secret" in hidden)
        assertTrue("visible" in hidden && "back" in hidden)
        assertTrue("id=\"again\"" in hidden, hidden)

        val shown = render(markdown, Context(rights = setOf("canB"))).html
        assertTrue("secret" in shown && "id=\"inside\"" in shown, shown)
    }

    @Test
    fun `tokens joined by an ampersand need every right`() {
        val markdown = "# P\n\n## S { #s data-rights=\"canA&canB\" }\n\nsecret"
        assertFalse("secret" in render(markdown, Context(rights = setOf("canA"))).html)
        assertTrue("secret" in render(markdown, Context(rights = setOf("canA", "canB"))).html)
    }

    @Test
    fun `raw html is escaped and unsafe links lose their target`() {
        val html = render("# P\n\n<script>alert(1)</script>\n\n[x](javascript:alert(1)) <b>b</b>").html
        assertFalse("<script>" in html, html)
        assertFalse("<b>" in html, html)
        assertFalse("javascript:" in html, html)
    }

    @Test
    fun `links point to the panel, the website or nowhere`() {
        val html = render(
            "# P\n\n[a](players.de.md#notes) [b](sanctions.md) [c](../servers.md#ssh) [d](#here) [e](https://example.com)",
        ).html
        assertTrue("href=\"/docs/players#notes\"" in html, html)
        assertFalse("sanctions" in html, html) // the reader may not open it: the text stays, the link goes
        assertTrue("href=\"https://docs.example.com/servers/#ssh\"" in html, html)
        assertTrue("href=\"#here\"" in html, html)
        // commonmark writes rel before href (sanitizeUrls), so check the attributes of the tag, not their order
        val external = Regex("<a [^>]*href=\"https://example.com\"[^>]*>").find(html)?.value.orEmpty()
        assertTrue("rel=\"noopener noreferrer\"" in external, html)
        assertTrue("target=\"_blank\"" in external, html)
    }

    @Test
    fun `admonitions become boxes with their title`() {
        val html = render("# P\n\n!!! warning \"Careful\"\n    Body **bold**.\n\n!!! tip\n    Tip text.\n\nAfter.").html
        assertTrue("<div class=\"admonition warning\"><p class=\"admonition-title\">Careful</p>" in html, html)
        assertTrue("<strong>bold</strong>" in html, html)
        assertTrue("<p class=\"admonition-title\">T-tip</p>" in html, html)
        assertTrue("<p>After.</p>" in html, html)
    }

    @Test
    fun `headings inside code blocks stay code`() {
        val html = render("# P\n\n```\n## not a heading { #x data-rights=\"canA\" }\n```\n\nafter").html
        assertTrue("## not a heading" in html, html)
        assertTrue("after" in html)
    }

    @Test
    fun `tables are rendered`() {
        val html = render("# P\n\n| a | b |\n|---|---|\n| 1 | 2 |").html
        assertTrue("<table class=\"handbook-table\">" in html, html)
    }
}
