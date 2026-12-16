package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SentEmbedTitlesTest {

    private fun payload(vararg texts: String) =
        EmbedPayloadDto(components = texts.map { EmbedComponentDto(type = "text", content = it) })

    @Test
    fun `derived title is the first text line without heading and markdown`() {
        assertEquals("Neue Regeln", SentEmbedTitles.derive(payload("", "## **Neue** Regeln <:pin:123>\nZweite Zeile")))
        assertEquals(SentEmbedTitles.NO_TEXT, SentEmbedTitles.derive(payload()))
    }

    @Test
    fun `long derived titles end with an ellipsis after 79 characters`() {
        val title = SentEmbedTitles.derive(payload("x".repeat(120)))
        assertEquals(80, title.length)
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun `old derived titles with markdown still count as derived`() {
        assertTrue(SentEmbedTitles.isDerived("**Hallo**", payload("Hallo")))
        assertTrue(SentEmbedTitles.isDerived("", payload("Hallo")))
        assertFalse(SentEmbedTitles.isDerived("Eigener Titel", payload("Hallo")))
    }

    @Test
    fun `resolve keeps a custom title and re-derives a derived one`() {
        val newPayload = payload("Neu")
        assertEquals("Eigen", SentEmbedTitles.resolve("Alt", wasDerived = true, requested = " Eigen ", payload = newPayload))
        assertEquals("Alt", SentEmbedTitles.resolve("Alt", wasDerived = false, requested = null, payload = newPayload))
        assertEquals("Neu", SentEmbedTitles.resolve("Alt", wasDerived = true, requested = null, payload = newPayload))
        assertEquals("Neu", SentEmbedTitles.resolve("Alt", wasDerived = false, requested = "", payload = newPayload))
        assertEquals("Neu", SentEmbedTitles.resolve("Alt", wasDerived = true, requested = "Alt", payload = newPayload))
    }
}
