package de.topicelite.admin_panel.discord.services

import kotlin.test.Test
import kotlin.test.assertEquals

class TranscriptMarkdownTest {

    private val markdown = TranscriptMarkdown(
        memberName = { if (it == 1L) "<Alice>" else null },
        channelName = { if (it == 2L) "support" else null },
    )

    @Test
    fun `escapes foreign text`() {
        assertEquals("&lt;script&gt;x&lt;/script&gt; &amp; &quot;q&quot;", markdown.message("<script>x</script> & \"q\""))
    }

    @Test
    fun `formats bold, italic and spoiler in messages`() {
        assertEquals("<strong>a</strong> <em>b</em> <span class=\"spoiler\">c</span>", markdown.message("**a** *b* ||c||"))
    }

    @Test
    fun `code keeps its content unformatted and escaped`() {
        assertEquals("x<code>**&lt;b&gt;**</code>y", markdown.message("x`**<b>**`y"))
        assertEquals("<pre><code>a &lt; b</code></pre>", markdown.message("```kotlin\na < b\n```"))
    }

    @Test
    fun `many code spans do not mix up their placeholders`() {
        val raw = (0..11).joinToString(" ") { "`c$it`" }
        val expected = (0..11).joinToString(" ") { "<code>c$it</code>" }
        assertEquals(expected, markdown.message(raw))
    }

    @Test
    fun `resolves mentions to escaped names and falls back to the id`() {
        assertEquals(
            "<span class=\"mention\">@&lt;Alice&gt;</span> <span class=\"mention\">@9</span> <span class=\"mention\">#support</span>",
            markdown.message("<@1> <@!9> <#2>"),
        )
    }

    @Test
    fun `containers render headings and subtext, messages do not`() {
        assertEquals(
            "<strong style=\"font-size: 17px; display: block; margin-bottom: 2px;\">Titel</strong><br><span class=\"subtext\">klein</span>",
            markdown.container("## Titel\n-# klein"),
        )
        assertEquals("## Titel", markdown.message("## Titel"))
    }

    @Test
    fun `line breaks become br`() {
        assertEquals("a<br>b", markdown.container("a\nb"))
    }
}
