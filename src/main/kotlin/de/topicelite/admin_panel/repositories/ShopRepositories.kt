package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CraftCategory
import de.topicelite.admin_panel.entities.CraftIngredient
import de.topicelite.admin_panel.entities.CraftRecipe
import de.topicelite.admin_panel.entities.CraftWorkbench
import de.topicelite.admin_panel.entities.SellItem
import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.entities.ShopItem
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface ShopDefinitionRepository : JpaRepository<ShopDefinition, Long> {
    fun findByShopKey(shopKey: String): ShopDefinition?
}

@Repository
interface ShopItemRepository : JpaRepository<ShopItem, Long> {
    fun findByShopOrderBySortOrderAsc(shop: ShopDefinition): List<ShopItem>
}

@Repository
interface SellShopRepository : JpaRepository<SellShop, Long> {
    fun findBySellKey(sellKey: String): SellShop?
}

@Repository
interface SellItemRepository : JpaRepository<SellItem, Long> {
    fun findBySellShopOrderBySortOrderAsc(sellShop: SellShop): List<SellItem>
}

@Repository
interface CraftCategoryRepository : JpaRepository<CraftCategory, Long> {
    fun findByCatKey(catKey: String): CraftCategory?
}

@Repository
interface CraftRecipeRepository : JpaRepository<CraftRecipe, Long>

@Repository
interface CraftIngredientRepository : JpaRepository<CraftIngredient, Long> {
    fun findByRecipeOrderBySortOrderAsc(recipe: CraftRecipe): List<CraftIngredient>
}

@Repository
interface CraftWorkbenchRepository : JpaRepository<CraftWorkbench, Long>
