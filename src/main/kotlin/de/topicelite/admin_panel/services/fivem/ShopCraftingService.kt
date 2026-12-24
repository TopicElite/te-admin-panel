package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.CraftCategory
import de.topicelite.admin_panel.entities.CraftIngredient
import de.topicelite.admin_panel.entities.CraftRecipe
import de.topicelite.admin_panel.entities.CraftWorkbench
import de.topicelite.admin_panel.entities.SellItem
import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.enums.SellCurrency
import de.topicelite.admin_panel.repositories.CraftCategoryRepository
import de.topicelite.admin_panel.repositories.CraftIngredientRepository
import de.topicelite.admin_panel.repositories.CraftRecipeRepository
import de.topicelite.admin_panel.repositories.CraftWorkbenchRepository
import de.topicelite.admin_panel.repositories.SellItemRepository
import de.topicelite.admin_panel.repositories.SellShopRepository
import de.topicelite.admin_panel.repositories.ShopDefinitionRepository
import de.topicelite.admin_panel.repositories.ShopItemRepository
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.requireInput
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** DTO for saving a shop (fully structured). */
data class ShopForm(
    val shopKey: String, val label: String,
    val blipId: Int?, val blipColour: Int?, val blipScale: Double?,
    val groupsText: String?, val locationsText: String?, val targetsText: String?, val modelText: String?,
    val rawLua: String?, val itemsText: String,
)

data class SellForm(
    val sellKey: String, val label: String, val ped: String?, val coordsText: String?,
    val heading: Double?, val scenario: String?, val useBlip: Boolean, val currency: String?,
    val blipSprite: Int?, val blipColor: Int?, val blipScale: Double?, val blipName: String?,
    val rawLua: String?, val itemsText: String,
)

data class RecipeForm(
    val categoryKey: String, val itemName: String, val label: String,
    val amount: Int?, val amountMin: Int?, val amountMax: Int?, val time: Int?, val successRate: Int?,
    val ingredientsText: String,
)

@Service
class ShopCraftingService(
    private val shopRepo: ShopDefinitionRepository,
    private val shopItemRepo: ShopItemRepository,
    private val sellRepo: SellShopRepository,
    private val sellItemRepo: SellItemRepository,
    private val catRepo: CraftCategoryRepository,
    private val recipeRepo: CraftRecipeRepository,
    private val ingredientRepo: CraftIngredientRepository,
    private val workbenchRepo: CraftWorkbenchRepository,
    private val pendingRemovalService: PendingRemovalService,
) {
    // Shops (ox_inventory)
    fun allShops(): List<ShopDefinition> = shopRepo.findAll().sortedBy { it.shopKey }
    fun shop(id: Long): ShopDefinition? = shopRepo.findById(id).orElse(null)
    fun shopItems(shop: ShopDefinition): List<ShopItem> = shopItemRepo.findByShopOrderBySortOrderAsc(shop)

    /**
     * Throws a readable message instead of running into the database's unique constraint, which would land the user
     * on the whitelabel error page. [existingId] owns the key, [editingId] is the record being edited (null when
     * creating).
     */
    private fun requireKeyFree(existingId: Long?, editingId: Long?, keyLabel: UiMessage, keyValue: String) {
        requireInput(existingId == null || existingId == editingId) { UiMessage("inventory.check.key-taken", keyLabel, keyValue) }
    }

    /**
     * [canEditRawLua] = `canEditItemRawLua` or administrator. Raw Lua and extra Lua go unchecked into the server Lua
     * state: without the right `rawLua` stays unchanged, and extra Lua is only accepted when it already stood on a
     * line of the shop.
     */
    @Transactional
    fun saveShop(id: Long?, f: ShopForm, canEditRawLua: Boolean): ShopDefinition {
        requireInput(f.shopKey.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.shop-key")) }
        requireKeyFree(shopRepo.findByShopKey(f.shopKey.trim())?.id, id, UiMessage("inventory.check.field.shop-key"), f.shopKey.trim())
        // These numbers go unwrapped into shops.lua: the same check as when generating.
        LuaGeneratorService.requireShopNumbers(null, f.groupsText, f.locationsText, f.targetsText)
        val shop = (id?.let { shopRepo.findById(it).orElse(null) } ?: ShopDefinition()).apply {
            shopKey = f.shopKey.trim(); label = f.label.trim()
            blipId = f.blipId; blipColour = f.blipColour; blipScale = f.blipScale
            groupsText = f.groupsText?.takeIf { it.isNotBlank() }
            locationsText = f.locationsText?.takeIf { it.isNotBlank() }
            targetsText = f.targetsText?.takeIf { it.isNotBlank() }
            modelText = f.modelText?.takeIf { it.isNotBlank() }
            if (canEditRawLua) rawLua = f.rawLua?.takeIf { it.isNotBlank() }
            publishState = PublishState.DRAFT; updatedAt = utcNow()
        }
        val saved = shopRepo.save(shop)
        if (id == null) pendingRemovalService.forget(RemovalScope.SHOP, saved.shopKey)
        val old = shopItemRepo.findByShopOrderBySortOrderAsc(saved)
        // The line editor only passes existing extra Lua through unchanged (it cannot be typed there), so without the
        // right only what already stood on the shop counts.
        val oldExtras = old.mapNotNull { it.extraLua?.trim()?.takeIf(String::isNotBlank) }.toMutableList()
        shopItemRepo.deleteAll(old)
        // Line format: name|price|grade|metadata|rest-lua; everything from column 5 on stays raw Lua.
        parseLines(f.itemsText, 5).forEachIndexed { idx, p ->
            val extra = p.getOrNull(4)?.takeIf { it.isNotBlank() }
            // Refusing also rolls back the deletion of the old lines via @Transactional.
            requireInput(extra == null || canEditRawLua || oldExtras.remove(extra)) { UiMessage("inventory.check.extra-lua-right", p[0]) }
            shopItemRepo.save(ShopItem(shop = saved, itemName = p[0], price = p[1].toIntOrNull() ?: 0,
                grade = p.getOrNull(2)?.takeIf { it.isNotBlank() }?.toIntOrNull(),
                metadataText = p.getOrNull(3)?.takeIf { it.isNotBlank() },
                extraLua = extra, sortOrder = idx))
        }
        return saved
    }

    @Transactional
    fun deleteShop(id: Long) {
        shopRepo.findById(id).ifPresent { shop ->
            shopItemRepo.deleteAll(shopItemRepo.findByShopOrderBySortOrderAsc(shop))
            shopRepo.delete(shop)
            pendingRemovalService.record(RemovalScope.SHOP, shop.shopKey)
        }
    }

    // Sell shops
    fun allSellShops(): List<SellShop> = sellRepo.findAll().sortedBy { it.sortOrder }
    fun sellShop(id: Long): SellShop? = sellRepo.findById(id).orElse(null)
    fun sellItems(shop: SellShop): List<SellItem> = sellItemRepo.findBySellShopOrderBySortOrderAsc(shop)

    /** [canEditRawLua] like in [saveShop]: without the right `rawLua` stays unchanged. */
    @Transactional
    fun saveSellShop(id: Long?, f: SellForm, canEditRawLua: Boolean): SellShop {
        requireInput(f.sellKey.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.sell-key")) }
        requireKeyFree(sellRepo.findBySellKey(f.sellKey.trim())?.id, id, UiMessage("inventory.check.field.sell-key"), f.sellKey.trim())
        LuaGeneratorService.requireCoordNumbers(null, f.coordsText)
        val shop = (id?.let { sellRepo.findById(it).orElse(null) } ?: SellShop()).apply {
            sellKey = f.sellKey.trim(); label = f.label.trim(); ped = f.ped?.takeIf { it.isNotBlank() }
            coordsText = f.coordsText?.takeIf { it.isNotBlank() }; heading = f.heading
            scenario = f.scenario?.takeIf { it.isNotBlank() }; useBlip = f.useBlip
            currency = SellCurrency.of(f.currency).lua
            blipSprite = f.blipSprite; blipColor = f.blipColor; blipScale = f.blipScale
            blipName = f.blipName?.takeIf { it.isNotBlank() }
            if (canEditRawLua) rawLua = f.rawLua?.takeIf { it.isNotBlank() }
            publishState = PublishState.DRAFT; updatedAt = utcNow()
        }
        val saved = sellRepo.save(shop)
        if (id == null) pendingRemovalService.forget(RemovalScope.SELL_SHOP, saved.sellKey)
        sellItemRepo.deleteAll(sellItemRepo.findBySellShopOrderBySortOrderAsc(saved))
        parseLines(f.itemsText, 2).forEachIndexed { idx, p ->
            sellItemRepo.save(SellItem(sellShop = saved, itemName = p[0], price = p[1].toIntOrNull() ?: 0, sortOrder = idx))
        }
        return saved
    }

    @Transactional
    fun deleteSellShop(id: Long) {
        sellRepo.findById(id).ifPresent { shop ->
            sellItemRepo.deleteAll(sellItemRepo.findBySellShopOrderBySortOrderAsc(shop))
            sellRepo.delete(shop)
            pendingRemovalService.record(RemovalScope.SELL_SHOP, shop.sellKey)
        }
    }

    // Crafting
    fun allCategories(): List<CraftCategory> = catRepo.findAll().sortedBy { it.sortOrder }
    fun allRecipes(): List<CraftRecipe> = recipeRepo.findAll().sortedBy { it.sortOrder }
    fun recipe(id: Long): CraftRecipe? = recipeRepo.findById(id).orElse(null)
    fun category(id: Long): CraftCategory? = catRepo.findById(id).orElse(null)
    fun ingredients(recipe: CraftRecipe): List<CraftIngredient> = ingredientRepo.findByRecipeOrderBySortOrderAsc(recipe)

    @Transactional
    fun saveCategory(id: Long?, catKey: String, label: String): CraftCategory {
        requireInput(catKey.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.category-key")) }
        requireKeyFree(catRepo.findByCatKey(catKey.trim())?.id, id, UiMessage("inventory.check.field.category-key"), catKey.trim())
        val cat = (id?.let { catRepo.findById(it).orElse(null) } ?: CraftCategory()).apply {
            this.catKey = catKey.trim(); this.label = label.trim(); publishState = PublishState.DRAFT
        }
        val saved = catRepo.save(cat)
        if (id == null) pendingRemovalService.forget(RemovalScope.CRAFTING, "Kategorie ${saved.catKey}")
        return saved
    }

    @Transactional
    fun deleteCategory(id: Long) {
        catRepo.findById(id).ifPresent { cat ->
            catRepo.delete(cat)
            pendingRemovalService.record(RemovalScope.CRAFTING, "Kategorie ${cat.catKey}")
        }
    }

    @Transactional
    fun saveRecipe(id: Long?, f: RecipeForm): CraftRecipe {
        requireInput(f.categoryKey.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.category")) }
        requireInput(f.itemName.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.recipe-item")) }
        val recipe = (id?.let { recipeRepo.findById(it).orElse(null) } ?: CraftRecipe()).apply {
            categoryKey = f.categoryKey.trim(); itemName = f.itemName.trim(); label = f.label.trim()
            amount = f.amount; amountMin = f.amountMin; amountMax = f.amountMax
            time = f.time; successRate = f.successRate; publishState = PublishState.DRAFT
        }
        val saved = recipeRepo.save(recipe)
        ingredientRepo.deleteAll(ingredientRepo.findByRecipeOrderBySortOrderAsc(saved))
        parseLines(f.ingredientsText, 2).forEachIndexed { idx, p ->
            ingredientRepo.save(CraftIngredient(recipe = saved, itemName = p[0], count = p[1].toIntOrNull() ?: 0, sortOrder = idx))
        }
        return saved
    }

    @Transactional
    fun deleteRecipe(id: Long) {
        recipeRepo.findById(id).ifPresent { recipe ->
            ingredientRepo.deleteAll(ingredientRepo.findByRecipeOrderBySortOrderAsc(recipe))
            recipeRepo.delete(recipe)
            pendingRemovalService.record(RemovalScope.CRAFTING, "Rezept ${recipe.label.ifBlank { recipe.itemName }}")
        }
    }

    // Workbenches (locations)
    fun allWorkbenches(): List<CraftWorkbench> = workbenchRepo.findAll().sortedBy { it.sortOrder }
    fun workbench(id: Long): CraftWorkbench? = workbenchRepo.findById(id).orElse(null)

    /** Category keys of a workbench (from categoriesText, one per line). */
    fun workbenchCategoryKeys(wb: CraftWorkbench): List<String> =
        wb.categoriesText?.lineSequence()?.map { it.trim() }?.filter { it.isNotBlank() }?.toList() ?: emptyList()

    @Transactional
    fun saveWorkbench(id: Long?, label: String, coordsText: String?, jobsText: String?, categoriesText: String?,
                      noCrime: Boolean, noState: Boolean): CraftWorkbench {
        requireInput(label.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.label")) }
        // Crafting has no raw Lua field; the coordinate was the only way to get code into the config here.
        LuaGeneratorService.requireCoordNumbers(null, coordsText)
        val wb = (id?.let { workbenchRepo.findById(it).orElse(null) } ?: CraftWorkbench()).apply {
            this.label = label.trim()
            this.coordsText = coordsText?.takeIf { it.isNotBlank() }
            this.jobsText = jobsText?.takeIf { it.isNotBlank() }
            this.categoriesText = categoriesText?.takeIf { it.isNotBlank() }
            this.noCrime = noCrime
            this.noState = noState
            publishState = PublishState.DRAFT
        }
        val saved = workbenchRepo.save(wb)
        return saved
    }

    @Transactional
    fun deleteWorkbench(id: Long) {
        workbenchRepo.findById(id).ifPresent { wb ->
            workbenchRepo.delete(wb)
            pendingRemovalService.record(RemovalScope.CRAFTING, "Werkbank ${wb.label}")
        }
    }

    // Testing getters (what is on the dev server and would be published)
    fun testingShops(): List<ShopDefinition> = shopRepo.findAll().filter { it.publishState == PublishState.TESTING }.sortedBy { it.shopKey }
    fun testingSells(): List<SellShop> = sellRepo.findAll().filter { it.publishState == PublishState.TESTING }.sortedBy { it.sortOrder }
    fun testingCategories(): List<CraftCategory> = catRepo.findAll().filter { it.publishState == PublishState.TESTING }.sortedBy { it.sortOrder }
    fun testingRecipes(): List<CraftRecipe> = recipeRepo.findAll().filter { it.publishState == PublishState.TESTING }.sortedBy { it.sortOrder }
    fun testingWorkbenches(): List<CraftWorkbench> = workbenchRepo.findAll().filter { it.publishState == PublishState.TESTING }.sortedBy { it.sortOrder }

    /** Deleted entries whose deletion is on the dev server; they count when publishing. */
    fun testingRemovals(scope: RemovalScope) = pendingRemovalService.testing(scope)

    // Publish: only TESTING (really on the dev server) → REVIEW, plus remembered deletions
    private fun <T> promoteTesting(all: List<T>, state: (T) -> PublishState, set: (T) -> Unit, save: (List<T>) -> Unit): Int {
        val testing = all.filter { state(it) == PublishState.TESTING }
        testing.forEach(set); save(testing); return testing.size
    }

    @Transactional
    fun publishShops(): Int = promoteTesting(shopRepo.findAll(), { it.publishState }, { it.publishState = PublishState.REVIEW }, { shopRepo.saveAll(it) }) +
        pendingRemovalService.publish(RemovalScope.SHOP)

    @Transactional
    fun publishSells(): Int = promoteTesting(sellRepo.findAll(), { it.publishState }, { it.publishState = PublishState.REVIEW }, { sellRepo.saveAll(it) }) +
        pendingRemovalService.publish(RemovalScope.SELL_SHOP)

    @Transactional
    fun publishCrafting(): Int =
        promoteTesting(catRepo.findAll(), { it.publishState }, { it.publishState = PublishState.REVIEW }, { catRepo.saveAll(it) }) +
        promoteTesting(recipeRepo.findAll(), { it.publishState }, { it.publishState = PublishState.REVIEW }, { recipeRepo.saveAll(it) }) +
        promoteTesting(workbenchRepo.findAll(), { it.publishState }, { it.publishState = PublishState.REVIEW }, { workbenchRepo.saveAll(it) }) +
        pendingRemovalService.publish(RemovalScope.CRAFTING)

    /** Parses lines `a|b[|c]`; ignores empty lines and # comments. */
    private fun parseLines(text: String, maxParts: Int): List<List<String>> =
        text.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split("|", limit = maxParts).map { it.trim() }
                if (parts.size >= 2 && parts[0].isNotBlank()) parts else null
            }.toList()
}

/** Formats child lines for the textarea (inverse of parseLines). */
object ShopLineFormat {
    /** `name|price|grade|metadata|rest-lua`; empty trailing columns are dropped (short lines stay short). */
    fun shopItems(items: List<ShopItem>): String = items.joinToString("\n") { i ->
        listOf(i.itemName, i.price.toString(), i.grade?.toString() ?: "", i.metadataText ?: "", i.extraLua ?: "")
            .dropLastWhile { it.isBlank() }.joinToString("|")
    }
    fun sellItems(items: List<SellItem>): String = items.joinToString("\n") { "${it.itemName}|${it.price}" }
    fun ingredients(items: List<CraftIngredient>): String = items.joinToString("\n") { "${it.itemName}|${it.count}" }
}
