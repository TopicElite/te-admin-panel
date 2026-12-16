package de.topicelite.admin_panel.enums

import kotlin.test.Test
import kotlin.test.assertEquals

/** Das Ankauf-Skript zahlt nur bei exakt `'black'` Schwarzgeld aus — alles andere ist Bargeld. */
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
