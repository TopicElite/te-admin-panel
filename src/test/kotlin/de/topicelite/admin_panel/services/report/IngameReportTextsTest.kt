package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.entities.IngameReportPlayer
import de.topicelite.admin_panel.entities.IngameReportShot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Text-Logik von `/report`: vor allem, dass keine Erwähnung in den internen Thread gelangt. */
class IngameReportTextsTest {

    @Test
    fun `defuse macht Erwaehnungen unwirksam`() {
        val text = IngameReportTexts.defuse("Hallo <@123456789012345678> und @everyone `x`")
        assertFalse(text.contains("<@1"))
        assertFalse(text.contains("@everyone"))
        assertFalse(text.contains("`"))
    }

    @Test
    fun `cleanTopic fasst Leerraum zusammen und kuerzt`() {
        assertEquals("Er hat mich überfahren", IngameReportTexts.cleanTopic("  Er   hat\nmich  überfahren "))
        assertEquals(IngameReportTexts.TOPIC_MAX, IngameReportTexts.cleanTopic("a".repeat(500)).length)
    }

    @Test
    fun `validateTopic verlangt mindestens fuenf Zeichen`() {
        assertNotNull(IngameReportTexts.validateTopic("abc"))
        assertNull(IngameReportTexts.validateTopic("abcde"))
    }

    @Test
    fun `charPath fuer jede Charakter-Kennung, ohne Pfad-Tricks`() {
        assertEquals("/fivem/character/char2:abc123/view", IngameReportTexts.charPath("char2:abc123"))
        assertEquals("/fivem/character/ABC12345/view", IngameReportTexts.charPath("ABC12345"))
        assertNull(IngameReportTexts.charPath("  "))
        val odd = IngameReportTexts.charPath("char1:../x")!!
        assertFalse(odd.contains(".."))
        assertTrue(odd.startsWith("/fivem/character/~"))
    }

    @Test
    fun `Meter und Sitze`() {
        assertEquals("+3 m", IngameReportTexts.signedMeters(2.6))
        assertEquals("−8 m", IngameReportTexts.signedMeters(-8.0))
        assertEquals("±0 m", IngameReportTexts.signedMeters(0.2))
        assertEquals("Fahrer", IngameReportTexts.seatLabel(-1))
        assertEquals("Sitz 3", IngameReportTexts.seatLabel(1))
        assertNull(IngameReportTexts.seatLabel(null))
    }

    @Test
    fun `Spielerblock enthaelt Discord nur als Klartext und bleibt unter der Grenze`() {
        val p = IngameReportPlayer(serverId = 87, discordId = 193000000000000441, fivemName = "tony", charName = "Tony Ricci",
            job = "LSPD", jobGrade = "Officer", distance = 9.0, heightDiff = 0.0, weapon = "Pistole",
            screenshotStatus = IngameReportShot.TIMEOUT)
        val block = IngameReportTexts.playerBlock(p, "tonyr")
        assertTrue(block.contains("`193000000000000441`"))
        assertFalse(block.contains("<@"))
        assertTrue(block.length <= IngameReportTexts.PLAYER_BLOCK_MAX)
        assertTrue(block.contains("Zeitüberschreitung"))
    }

    @Test
    fun `fileName nur sichere Zeichen`() {
        val p = IngameReportPlayer(serverId = 5, charName = "Jürgen <Müller>")
        assertEquals("5_J_rgen_M_ller.jpg", IngameReportTexts.fileName(p, "jpg"))
    }
}
