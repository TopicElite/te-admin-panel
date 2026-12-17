package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Payout currency of a sell shop (field `currency` of the sell config).
 * `server.lua` knows exactly two cases: `'black'` pays `black_money`, **any other value** pays cash,
 * so `black_money`, `bank` or `black ` with a trailing space silently become cash.
 * [lua] is stored as text in `sell_shops.currency`.
 */
enum class SellCurrency(val lua: String, override val labelKey: String) : Translatable {
    CASH("cash", "inventory.currency.cash"),
    BLACK("black", "inventory.currency.black");

    companion object {
        /** Anything but `black` (trimmed, case-insensitive) becomes [CASH], same as the resource. */
        fun of(raw: String?): SellCurrency =
            if (raw?.trim().equals(BLACK.lua, ignoreCase = true)) BLACK else CASH
    }
}
