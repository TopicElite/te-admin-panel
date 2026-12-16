package de.topicelite.admin_panel.services.livemap

import de.topicelite.admin_panel.models.PlayerPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Der Snapshot ist die einzige Quelle der Live-Karte. Zwei Eigenschaften muessen halten:
 * Spieler, die im neuen Batch fehlen, verschwinden sofort (sonst geistern Karteileichen ueber
 * die Karte, weil es kein Timeout gibt), und Eintraege ohne aufloesbare Discord-ID fallen raus.
 */
class LiveMapPositionServiceTest {

    private fun pos(discordId: String?, x: Double = 0.0) =
        PlayerPosition(playerId = 1L, discordId = discordId, worldX = x, worldY = 0.0, heading = null)

    @Test
    fun `discord-Praefix wird abgeschnitten und als Schluessel genutzt`() {
        val service = LiveMapPositionService()
        service.updateAll(listOf(pos("discord:123")))
        assertEquals(1, service.getAll().size)
    }

    @Test
    fun `wer im neuen Batch fehlt verschwindet sofort`() {
        val service = LiveMapPositionService()
        service.updateAll(listOf(pos("discord:1"), pos("discord:2")))
        assertEquals(2, service.getAll().size)

        service.updateAll(listOf(pos("discord:1")))
        assertEquals(1, service.getAll().size)
        assertTrue(service.getAll().all { it.discordId == "discord:1" })
    }

    @Test
    fun `leerer Batch leert die Karte`() {
        val service = LiveMapPositionService()
        service.updateAll(listOf(pos("discord:1")))
        service.updateAll(emptyList())
        assertTrue(service.getAll().isEmpty())
    }

    @Test
    fun `Positionen desselben Spielers werden ueberschrieben statt angehaeuft`() {
        val service = LiveMapPositionService()
        service.updateAll(listOf(pos("discord:1", x = 10.0)))
        service.updateAll(listOf(pos("discord:1", x = 99.0)))
        assertEquals(1, service.getAll().size)
        assertEquals(99.0, service.getAll().first().worldX)
    }

    @Test
    fun `Eintraege ohne aufloesbare Discord-ID fallen raus`() {
        val service = LiveMapPositionService()
        service.updateAll(listOf(pos(null), pos("discord:keine-zahl"), pos("discord:7")))
        assertEquals(1, service.getAll().size)
    }
}
