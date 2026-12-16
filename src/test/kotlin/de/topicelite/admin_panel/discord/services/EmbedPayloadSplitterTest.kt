package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EmbedPayloadSplitterTest {

    private fun text(content: String) = EmbedComponentDto(type = "text", content = content)
    private val separator = EmbedComponentDto(type = "separator", divider = true)

    @Test
    fun `small payload stays one message`() {
        val payload = EmbedPayloadDto(components = listOf(text("a"), separator, text("b")))
        assertEquals(listOf(payload), EmbedPayloadSplitter.split(payload))
    }

    @Test
    fun `long text is split at line breaks and every part fits`() {
        val line = "x".repeat(100)
        val payload = EmbedPayloadDto(accentColor = "#FF0000", components = listOf(text(List(100) { line }.joinToString("\n"))))
        val parts = EmbedPayloadSplitter.split(payload)
        assertTrue(parts.size > 1)
        parts.forEach { part ->
            assertEquals("#FF0000", part.accentColor)
            assertTrue(part.components.sumOf { it.content!!.length } <= EmbedPayloadSplitter.MAX_TEXT_PER_MESSAGE)
        }
        assertEquals(100, parts.sumOf { p -> p.components.sumOf { it.content!!.lines().size } })
    }

    @Test
    fun `separators at the edges of a part are dropped`() {
        val big = "y".repeat(EmbedPayloadSplitter.MAX_TEXT_PER_MESSAGE - 10)
        val parts = EmbedPayloadSplitter.split(EmbedPayloadDto(components = listOf(text(big), separator, text(big))))
        assertEquals(2, parts.size)
        parts.forEach { assertEquals(listOf("text"), it.components.map { c -> c.type }) }
    }
}
