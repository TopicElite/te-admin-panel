package de.topicelite.admin_panel.services.fivem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FiveMIdKindTest {

    @Test
    fun `kind is recognised by its prefix`() {
        assertEquals(FiveMIdKind.LICENSE1, FiveMIdKind.of("license:abc"))
        assertEquals(FiveMIdKind.LICENSE2, FiveMIdKind.of("license2:abc"))
        assertEquals(FiveMIdKind.STEAM, FiveMIdKind.of("steam:110000"))
        assertEquals(FiveMIdKind.FIVEM, FiveMIdKind.of("fivem:42"))
        assertEquals(FiveMIdKind.LIVE, FiveMIdKind.of("live:1"))
        assertEquals(FiveMIdKind.XBL, FiveMIdKind.of("xbl:1"))
        assertNull(FiveMIdKind.of("discord:1"))
        assertNull(FiveMIdKind.of("ip:127.0.0.1"))
    }

    @Test
    fun `labels stay as the pages show them`() {
        assertEquals(
            listOf("License1: 2", "License2: 2", "SteamId: 2", "LiveId: 2", "XBlId: 2", "FiveMId"),
            FiveMIdKind.entries.map { it.multipleLabel(2) },
        )
        assertEquals(listOf("License1", "License2", "Steam", "Live", "Xbox Live", "FiveM"), FiveMIdKind.entries.map { it.sharedLabel })
    }
}
