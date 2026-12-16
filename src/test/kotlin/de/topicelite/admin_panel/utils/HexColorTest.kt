package de.topicelite.admin_panel.utils

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class HexColorTest {

    @Test
    fun `six upper case digits with leading zeros`() {
        assertEquals("#5865F2", HexColor.of(0x5865F2))
        assertEquals("#0000FF", HexColor.of(0xFF))
        assertEquals("#000000", HexColor.of(0))
    }

    @Test
    fun `alpha byte is dropped`() {
        assertEquals("#FF0000", HexColor.of(0xFFFF0000.toInt()))
        assertEquals("#FFFFFF", HexColor.of(-1))
    }
}
