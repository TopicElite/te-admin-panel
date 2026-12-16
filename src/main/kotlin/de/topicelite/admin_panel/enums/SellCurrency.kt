package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Auszahlungs-Währung eines Ankauf-Shops (Feld `currency` der Ankauf-Config).
 * `server.lua` kennt genau zwei Fälle: `'black'` zahlt `black_money` aus, **jeder andere Wert**
 * Bargeld — `black_money`, `bank` oder `black ` mit Leerzeichen also stillschweigend Bargeld.
 * Gespeichert wird [lua] als Text in `sell_shops.currency`.
 */
enum class SellCurrency(val lua: String, override val labelKey: String) : Translatable {
    CASH("cash", "inventory.currency.cash"),
    BLACK("black", "inventory.currency.black");

    companion object {
        /** Alles außer `black` (nach trim, Groß/klein egal) wird [CASH] — so verhält sich auch die Resource. */
        fun of(raw: String?): SellCurrency =
            if (raw?.trim().equals(BLACK.lua, ignoreCase = true)) BLACK else CASH
    }
}
