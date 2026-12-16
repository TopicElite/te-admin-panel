package de.topicelite.admin_panel.services.report

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IngameReportImageFormatTest {

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun `recognises JPEG, PNG and WebP by their signature`() {
        assertEquals("jpg", IngameReportImageFormat.extensionOf(bytes(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals("png", IngameReportImageFormat.extensionOf(bytes(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D)))
        assertEquals("webp", IngameReportImageFormat.extensionOf("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun `rejects other content and too short data`() {
        assertNull(IngameReportImageFormat.extensionOf("GIF89a".toByteArray()))
        assertNull(IngameReportImageFormat.extensionOf(bytes(0xFF, 0xD8, 0xFF)))
        assertNull(IngameReportImageFormat.extensionOf("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)))
    }
}
