package de.topicelite.admin_panel.discord.services

import kotlin.test.Test
import kotlin.test.assertEquals

/** Verteilung der Beweis-Dateien auf Nachrichten (Anzahl- und Größengrenze je Nachricht). */
class DiscordModerationChunkFilesTest {

    private fun file(name: String, size: Int) = name to ByteArray(size)

    @Test
    fun `hoechstens maxFiles Dateien je Nachricht`() {
        val files = (1..5).map { file("f$it", 1) }
        val chunks = DiscordModerationService.chunkFiles(files, maxFiles = 2, maxBytes = 100)
        assertEquals(listOf(listOf("f1", "f2"), listOf("f3", "f4"), listOf("f5")), chunks.map { c -> c.map { it.first } })
    }

    @Test
    fun `neue Nachricht, wenn die Groessengrenze ueberschritten wuerde`() {
        val files = listOf(file("a", 60), file("b", 50), file("c", 40))
        val chunks = DiscordModerationService.chunkFiles(files, maxFiles = 10, maxBytes = 100)
        assertEquals(listOf(listOf("a"), listOf("b", "c")), chunks.map { c -> c.map { it.first } })
    }

    @Test
    fun `keine Dateien, keine Nachrichten`() {
        assertEquals(emptyList(), DiscordModerationService.chunkFiles(emptyList(), maxFiles = 10, maxBytes = 100))
    }
}
