package de.topicelite.admin_panel.enums

import kotlin.test.Test
import kotlin.test.assertEquals

/** The sell script pays dirty money only for exactly `'black'`; anything else is cash. */
class SellCurrencyTest {

    @Test
    fun `black wird erkannt, auch mit Leerzeichen und Grossschreibung`() {
        assertEquals(SellCurrency.BLACK, SellCurrency.of("black"))
        assertEquals(SellCurrency.BLACK, SellCurrency.of(" black "))
        assertEquals(SellCurrency.BLACK, SellCurrency.of("Black"))
    }

    @Test
    fun `alles andere wird cash`() {
        for (raw in listOf(null, "", "  ", "cash", "bank", "black_money", "money")) {
            assertEquals(SellCurrency.CASH, SellCurrency.of(raw), "Eingabe: $raw")
        }
    }
}
