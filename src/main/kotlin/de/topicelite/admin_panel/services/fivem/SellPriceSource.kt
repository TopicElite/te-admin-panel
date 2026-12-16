package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.entities.WebUserPermissions
import org.springframework.stereotype.Component

/** Who changes prices, for the log of a price catalog. */
data class PriceActor(val name: String, val id: String)

/** The price catalog asks for a confirmation (checkbox in the form): nothing was saved, [warnings] go to the page. */
class PriceWarningsException(val warnings: List<String>) : RuntimeException(warnings.joinToString(" "))

/** Result of saving a sell shop: [revisionId] = catalog revision with the changed prices, if any. */
data class SellSaveResult(val shop: SellShop, val revisionId: Long?, val keptCatalogPrices: Int)

/** Prices of a catalog for the generated sell file: effective price and key per row ([keyOf] shop key + item). */
class CatalogSellPrices(val prices: Map<String, Int>, val keyOf: (sellKey: String, itemName: String) -> String)

/**
 * Where the prices of the sell shops (`/fivem/sellshops`) come from. Core interface: without a price catalog
 * ([PlainSellPrices]) the entered price counts and the generated file carries no key. A script module with a
 * catalog provides the full version as `@Primary` bean (prices as catalog revisions, effective price in the file).
 * Docs: `docs/modules.md` → "For developers".
 */
interface SellPriceSource {
    /** Prices are linked to a catalog right now (the editor shows the hint). */
    val linked: Boolean

    /** Whether the user may change linked prices (catalog revision with comment). */
    fun mayEditPrices(permissions: WebUserPermissions): Boolean

    /**
     * Saves the sell shop and, when linked, its prices in one transaction. [actor] `null` = the user may not change
     * linked prices. Throws [PriceWarningsException] while the catalog wants a confirmation and [confirmed] is false.
     */
    fun saveSellShop(id: Long?, form: SellForm, canEditRawLua: Boolean, actor: PriceActor?, comment: String?, confirmed: Boolean): SellSaveResult

    /** Prices for the generator; `null` = no catalog, the file carries the entered prices. */
    fun generatorPrices(): CatalogSellPrices?
}

/** Default without a price catalog: the price entered in the editor. */
@Component
class PlainSellPrices(private val shops: ShopCraftingService) : SellPriceSource {
    override val linked: Boolean get() = false
    override fun mayEditPrices(permissions: WebUserPermissions): Boolean = false
    override fun saveSellShop(id: Long?, form: SellForm, canEditRawLua: Boolean, actor: PriceActor?, comment: String?, confirmed: Boolean) =
        SellSaveResult(shops.saveSellShop(id, form, canEditRawLua), null, 0)
    override fun generatorPrices(): CatalogSellPrices? = null
}
