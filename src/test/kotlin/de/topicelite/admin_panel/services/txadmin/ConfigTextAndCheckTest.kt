package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService.ConfigException
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConfigTextAndCheckTest {

    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    @Test
    fun `BOM and CRLF are dropped for the form and restored on write`() {
        val original = bom + "a\r\nb\r\n".toByteArray()
        val decoded = ConfigText.decode(original)
        assertTrue(decoded.bom)
        assertTrue(decoded.crlf)
        assertEquals("a\nb\n", ConfigText.editorText(decoded))
        assertContentEquals(original, ConfigText.encode("a\nb\n", decoded.bom, decoded.crlf))
    }

    @Test
    fun `form text is normalized to LF without BOM`() {
        assertEquals("a\nb\nc", ConfigText.normalize("﻿a\r\nb\rc"))
    }

    @Test
    fun `the diff counts added and removed lines`() {
        val diff = ConfigText.unifiedDiff("x", "x", listOf("a", "b"), listOf("a", "c", "d"))
        assertEquals(2, diff.added)
        assertEquals(1, diff.removed)
        assertEquals("", ConfigText.unifiedDiff("x", "x", listOf("a"), listOf("a")).text)
    }

    @Test
    fun `server cfg without endpoints is refused`() {
        assertFailsWith<ConfigException> { ConfigContentCheck.check("Test", "server.cfg", "endpoint_add_tcp \"0.0.0.0:30120\"\n") { emptySet() } }
    }

    @Test
    fun `control characters are refused`() {
        assertFailsWith<ConfigException> { ConfigContentCheck.check("Test", "configs/a.cfg", "set a 1\n\u0001") { emptySet() } }
    }

    @Test
    fun `exec on a missing panel config is refused, outside paths only warn`() {
        assertFailsWith<ConfigException> { ConfigContentCheck.check("Test", "configs/a.cfg", "exec configs/b.cfg") { emptySet() } }
        val warnings = ConfigContentCheck.check("Test", "configs/a.cfg", "exec resources.cfg\n+set x 1\nexec configs/b.cfg") { setOf("configs/b.cfg") }
        assertEquals(listOf("txadmin.config.exec-outside", "txadmin.config.plus-set"), warnings.map { it.key })
    }

    @Test
    fun `the server list is only read when an exec needs it`() {
        ConfigContentCheck.check("Test", "configs/a.cfg", "set a 1\nexec @res/x.cfg") { error("not needed") }
    }

    @Test
    fun `resources come from the embedded base64 json`() {
        val json = """[{"subPath":"[core]","resources":[{"name":"b","status":"started","version":"(1.0)"},{"name":"A","status":"stopped"}]}]"""
        val html = "<script>JSON.parse(atob(`${Base64.getEncoder().encodeToString(json.toByteArray())}`))</script>"
        val resources = LegacyResourcePage.parse(html, jacksonObjectMapper())
        assertEquals(listOf("A", "b"), resources.map { it.name })
        assertEquals("1.0", resources[1].version)
        assertEquals("[core]", resources[0].group)
    }

    @Test
    fun `an unknown resources page fails loudly`() {
        assertFailsWith<TxAdminException> { LegacyResourcePage.parse("<html></html>", jacksonObjectMapper()) }
    }

    @Test
    fun `the console buffer cuts at a line start`() {
        val buffer = ConsoleBuffer(10)
        buffer.reset("aaaa\nbbbb\n")
        buffer.append("cc\n")
        assertEquals("bbbb\ncc\n", buffer.toString())
        assertEquals("cc\n", buffer.tail(3))
    }

    @Test
    fun `the server log keeps the newest entries`() {
        val buffer = ServerLogBuffer(2)
        val entries = (1L..3L).map { TxAdminLiveHub.ServerLogEntry(it, "t", null, "", "m$it") }
        buffer.reset(entries)
        assertEquals(listOf(2L, 3L), buffer.toList().map { it.ts })
        assertEquals(listOf(3L), buffer.tail(1).map { it.ts })
    }

    @Test
    fun `a time already past today means tomorrow`() {
        val now = ZonedDateTime.of(2026, 12, 9, 22, 30, 45, 0, ZoneOffset.UTC)
        assertEquals(30, TxAdminService.minutesUntil(LocalTime.of(23, 0), now))
        assertEquals(24 * 60L - 30, TxAdminService.minutesUntil(LocalTime.of(22, 0), now))
        assertEquals(24 * 60L, TxAdminService.minutesUntil(LocalTime.of(22, 30), now))
    }
}
