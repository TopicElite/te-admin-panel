package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.TestMessages
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TemplateRendererTest {

    private val allowed = setOf("panel.name", "reason", "until", "player.mention", "panel.logo")

    /** The problems as the German settings page shows them. */
    private fun problemTexts(template: MessageTemplate, allowed: Set<String>): List<String> =
        TemplateRenderer.problems(template, allowed).map { TestMessages.german(it) }

    @Test
    fun `known placeholders pass, unknown ones are named`() {
        val ok = MessageTemplate(title = "{panel.name}", description = "**Grund:** {reason}")
        assertEquals(emptyList(), problemTexts(ok, allowed))

        val bad = MessageTemplate(title = "{panel.name} {version}", footerText = "{secret.token}")
        assertEquals(listOf("Unbekannte Platzhalter: {version}, {secret.token}"), problemTexts(bad, allowed))
    }

    @Test
    fun `color, empty message, lengths and addresses are checked`() {
        val problems = problemTexts(
            MessageTemplate(color = "red", thumbnailUrl = "javascript:alert(1)", imageUrl = "https://x.org/" + "a".repeat(600)),
            allowed,
        )
        assertEquals(
            listOf(
                "Die Farbe muss die Form #rrggbb haben.",
                "Titel oder Text muss gefüllt sein.",
                "Vorschaubild: nur eine http(s)-Adresse oder ein Platzhalter.",
                "Bild: Adresse ist länger als 512 Zeichen.",
            ),
            problems,
        )
        assertTrue(problemTexts(MessageTemplate(title = "x".repeat(257)), allowed).single().startsWith("Titel ist zu lang"))
    }

    @Test
    fun `placeholders are filled once and lines with an empty value are dropped`() {
        val text = "**Von:** {player.mention}\n**Bis:** {until}\n**Grund:** {reason}"
        val filled = TemplateRenderer.fill(text, mapOf("player.mention" to "<@1>", "until" to "", "reason" to "{panel.name}"))
        assertEquals("**Von:** <@1>\n**Grund:** {panel.name}", filled)
    }

    @Test
    fun `text without placeholders and unknown braces stay as they are`() {
        assertEquals("Keine {Klammer} hier", TemplateRenderer.fill("Keine {Klammer} hier", emptyMap()))
    }

    @Test
    fun `render fills all parts, adds the timestamp and drops invalid addresses`() {
        val template = MessageTemplate(
            authorName = "{panel.name}", title = "Gebannt", description = "Grund: {reason}", color = "#00b600",
            thumbnailUrl = "{panel.logo}", imageUrl = "https://example.org/a.png", footerText = "Fuß", footerTimestamp = true,
        )
        val message = TemplateRenderer.render(template, mapOf("panel.name" to "Panel", "reason" to "Test", "panel.logo" to ""), Instant.ofEpochSecond(1000))

        assertEquals("-# Panel\n## Gebannt\nGrund: Test", message.headline())
        assertEquals(0x00b600, message.color)
        assertNull(message.thumbnailUrl)
        assertEquals("https://example.org/a.png", message.imageUrl)
        assertEquals("Fuß · <t:1000:f>", message.footer)
    }

    @Test
    fun `footer without text is only the timestamp, or empty without it`() {
        val values = mapOf("delayed" to "")
        assertEquals("<t:5:f>", TemplateRenderer.render(MessageTemplate(title = "t", footerText = "{delayed}"), values, Instant.ofEpochSecond(5)).footer)
        assertEquals("", TemplateRenderer.render(MessageTemplate(title = "t", footerTimestamp = false), values).footer)
    }
}
