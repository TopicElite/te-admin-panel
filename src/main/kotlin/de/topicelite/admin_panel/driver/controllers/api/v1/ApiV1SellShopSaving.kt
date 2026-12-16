package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.canEditRawLua
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.validated
import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.fivem.PriceActor
import de.topicelite.admin_panel.services.fivem.PriceWarningsException
import de.topicelite.admin_panel.services.fivem.SellPriceSource
import de.topicelite.admin_panel.services.fivem.SellSaveResult
import de.topicelite.admin_panel.services.fivem.ShopCraftingService

/** Saving and answering for the sell shops of [ApiV1ShopCraftingController], where the economy catalogue joins in. */
class ApiV1SellShopSaving(
    private val service: ShopCraftingService,
    private val sellPrices: SellPriceSource,
    private val webUserRepository: WebUserRepository,
    private val answers: ApiV1WriteAnswers,
) {

    /**
     * Like `ShopCraftingController.saveSellShop`: whoever may change prices (`SellPriceSource.mayEditPrices`) sends them
     * as a catalogue revision, otherwise catalogue prices stay. Catalogue warnings → `409 ECONOMY_WARNINGS`, nothing
     * saved; send again with `economyConfirmed: true`.
     */
    fun save(principal: ApiPrincipal, id: Long?, values: Map<String, Any?>, body: Map<String, Any?>): SellSaveResult {
        val form = ApiV1InventoryFields.sellForm(values)
        val comment = ApiV1InventoryFields.str(body, "economyComment")
        val confirmed = ApiV1.bool(body, "economyConfirmed") ?: false
        val actor = if (sellPrices.mayEditPrices(principal.permissions)) {
            val user = ApiV1.owner(webUserRepository, principal).user
            PriceActor(user.username, "discord:${user.discordIdLong}")
        } else null
        return try {
            validated { sellPrices.saveSellShop(id, form, canEditRawLua(principal), actor, comment, confirmed) }
        } catch (e: PriceWarningsException) {
            throw ApiRequestException(409, "ECONOMY_WARNINGS",
                "Nichts gespeichert — der Wirtschafts-Katalog meldet: ${e.warnings.joinToString(" ")}",
                mapOf("warnings" to e.warnings, "hint" to "Geprüft und gewollt? Dann mit \"economyConfirmed\": true erneut senden."))
        }
    }

    fun result(principal: ApiPrincipal, r: SellSaveResult): Map<String, Any?> =
        answers.written(dto(r.shop, canEditRawLua(principal)), service.sellItems(r.shop).map { it.itemName }) + mapOf(
            "economy" to linkedMapOf(
                "linked" to sellPrices.linked,
                "revisionId" to r.revisionId,
                "keptCatalogPrices" to r.keptCatalogPrices,
            ),
        )

    fun dto(s: SellShop, withRawLua: Boolean): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to s.id).apply {
            putAll(ApiV1InventoryFields.sellValues(s, service.sellItems(s), withRawLua))
            if (!withRawLua && !s.rawLua.isNullOrBlank()) put("rawLuaHidden", true)
            put("publishState", s.publishState.name)
            put("createdAt", ApiV1.iso(s.createdAt))
            put("updatedAt", ApiV1.iso(s.updatedAt))
        }
}
