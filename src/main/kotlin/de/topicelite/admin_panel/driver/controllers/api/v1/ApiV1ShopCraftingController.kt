package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.DRAFT_HINT
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.canEditRawLua
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.notFound
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.requireExtraLuaRight
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.requireRawLuaRight
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.validated
import de.topicelite.admin_panel.entities.CraftCategory
import de.topicelite.admin_panel.entities.CraftRecipe
import de.topicelite.admin_panel.entities.CraftWorkbench
import de.topicelite.admin_panel.entities.SellShop
import de.topicelite.admin_panel.entities.ShopDefinition
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.fivem.SellPriceSource
import de.topicelite.admin_panel.services.fivem.ShopCraftingService
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Inventar per Token, Teil 2 (`docs/api.md#inventory`): Shops (ox_inventory), Ankauf-Shops
 * und Crafting (je ein eigenes Skript, Pfad je Server) lesen, anlegen, ändern, löschen. Gespeichert wird über
 * `ShopCraftingService` bzw. `SellPriceSource` wie in `ShopCraftingController`, immer als Entwurf (DRAFT).
 *
 * Schlüssel im Pfad: Shops `shopKey`, Ankauf `sellKey`, Kategorien `catKey`; Rezepte und Werkbänke haben keinen
 * eindeutigen Namen und laufen über ihre ID. Item-Namen in Zeilen, die es nicht gibt, sperren nicht (wie im Browser),
 * stehen aber als `warnings` in der Antwort.
 */
@RestController
@RequestMapping("/api/v1")
class ApiV1ShopCraftingController(
    private val service: ShopCraftingService,
    private val sellPrices: SellPriceSource,
    private val itemRepository: ItemDefinitionRepository,
    private val webUserRepository: WebUserRepository,
) {
    private val log = LoggerFactory.getLogger(ApiV1ShopCraftingController::class.java)
    private val answers = ApiV1WriteAnswers(itemRepository)
    private val sellShops = ApiV1SellShopSaving(service, sellPrices, webUserRepository, answers)

    @Transactional(readOnly = true)
    @GetMapping("/shops")
    fun shops(authentication: Authentication): Map<String, Any?> {
        requireShops(ApiV1.principal(authentication))
        val list = service.allShops()
        return linkedMapOf("count" to list.size, "shops" to list.map { s ->
            linkedMapOf("id" to s.id, "shopKey" to s.shopKey, "label" to s.label, "rows" to service.shopItems(s).size,
                "publishState" to s.publishState.name, "updatedAt" to ApiV1.iso(s.updatedAt))
        })
    }

    @Transactional(readOnly = true)
    @GetMapping("/shops/{shopKey}")
    fun shop(authentication: Authentication, @PathVariable shopKey: String): Map<String, Any?> {
        val principal = ApiV1.principal(authentication)
        requireShops(principal)
        return shopDto(findShop(shopKey), canEditRawLua(principal))
    }

    @Transactional
    @PostMapping("/shops")
    fun createShop(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireShops(principal)
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.SHOP_FIELDS)
        requireRawLuaRight(principal, sent = (body["rawLua"] as? String)?.isNotBlank() == true)
        val form = ApiV1InventoryFields.shopForm(body)
        requireExtraLuaRight(principal, form.itemsText, emptyList())
        val saved = validated { service.saveShop(null, form, canEditRawLua(principal)) }
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): shop {} created", principal.tokenId, principal.displayPrefix, saved.shopKey)
        ResponseEntity.status(HttpStatus.CREATED).body(written(shopDto(saved, canEditRawLua(principal)), shopItemNames(saved)))
    }

    /** Ohne `items` bleiben die Zeilen stehen; mit `items` ersetzt die Liste alle Zeilen (wie der Zeilen-Editor). */
    @Transactional
    @PatchMapping("/shops/{shopKey}")
    fun updateShop(
        authentication: Authentication,
        @PathVariable shopKey: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireShops(principal)
        val shop = findShop(shopKey)
        ApiV1.target(request, shop.id)
        val raw = canEditRawLua(principal)
        requireRawLuaRight(principal, sent = body.containsKey("rawLua"))
        val rows = service.shopItems(shop)
        val merged = ApiV1InventoryFields.merge(ApiV1InventoryFields.shopValues(shop, rows, raw), body, ApiV1InventoryFields.SHOP_FIELDS)
        val form = ApiV1InventoryFields.shopForm(merged)
        requireExtraLuaRight(principal, form.itemsText, rows.mapNotNull { it.extraLua?.takeIf(String::isNotBlank) })
        val saved = validated { service.saveShop(shop.id, form, raw) }
        log.info("API token {} ({}): shop {} updated", principal.tokenId, principal.displayPrefix, saved.shopKey)
        written(shopDto(saved, raw), shopItemNames(saved))
    }

    @Transactional
    @DeleteMapping("/shops/{shopKey}")
    fun deleteShop(authentication: Authentication, @PathVariable shopKey: String, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireShops(principal)
            val shop = findShop(shopKey)
            ApiV1.target(request, shop.id)
            service.deleteShop(shop.id!!)
            log.info("API token {} ({}): shop {} deleted", principal.tokenId, principal.displayPrefix, shop.shopKey)
            linkedMapOf("shopKey" to shop.shopKey, "deleted" to true, "nextStep" to ApiV1InventoryController.REMOVAL_HINT)
        }

    @Transactional(readOnly = true)
    @GetMapping("/sellshops")
    fun sellShops(authentication: Authentication): Map<String, Any?> {
        requireShops(ApiV1.principal(authentication))
        val list = service.allSellShops()
        return linkedMapOf("count" to list.size, "economyLinked" to sellPrices.linked, "sellshops" to list.map { s ->
            linkedMapOf("id" to s.id, "sellKey" to s.sellKey, "label" to s.label, "rows" to service.sellItems(s).size,
                "publishState" to s.publishState.name, "updatedAt" to ApiV1.iso(s.updatedAt))
        })
    }

    @Transactional(readOnly = true)
    @GetMapping("/sellshops/{sellKey}")
    fun sellShop(authentication: Authentication, @PathVariable sellKey: String): Map<String, Any?> {
        val principal = ApiV1.principal(authentication)
        requireShops(principal)
        return sellShops.dto(findSellShop(sellKey), canEditRawLua(principal))
    }

    @Transactional
    @PostMapping("/sellshops")
    fun createSellShop(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireShops(principal)
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.SELL_FIELDS + ApiV1InventoryFields.SELL_REQUEST_FIELDS)
        requireRawLuaRight(principal, sent = (body["rawLua"] as? String)?.isNotBlank() == true)
        val result = sellShops.save(principal, null, body - ApiV1InventoryFields.SELL_REQUEST_FIELDS, body)
        ApiV1.target(request, result.shop.id)
        log.info("API token {} ({}): sell shop {} created", principal.tokenId, principal.displayPrefix, result.shop.sellKey)
        ResponseEntity.status(HttpStatus.CREATED).body(sellShops.result(principal, result))
    }

    @Transactional
    @PatchMapping("/sellshops/{sellKey}")
    fun updateSellShop(
        authentication: Authentication,
        @PathVariable sellKey: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireShops(principal)
        val shop = findSellShop(sellKey)
        ApiV1.target(request, shop.id)
        requireRawLuaRight(principal, sent = body.containsKey("rawLua"))
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.SELL_FIELDS + ApiV1InventoryFields.SELL_REQUEST_FIELDS)
        val changes = body - ApiV1InventoryFields.SELL_REQUEST_FIELDS
        val merged = ApiV1InventoryFields.merge(
            ApiV1InventoryFields.sellValues(shop, service.sellItems(shop), canEditRawLua(principal)), changes,
            ApiV1InventoryFields.SELL_FIELDS,
        )
        val result = sellShops.save(principal, shop.id, merged, body)
        log.info("API token {} ({}): sell shop {} updated", principal.tokenId, principal.displayPrefix, result.shop.sellKey)
        sellShops.result(principal, result)
    }

    @Transactional
    @DeleteMapping("/sellshops/{sellKey}")
    fun deleteSellShop(authentication: Authentication, @PathVariable sellKey: String, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireShops(principal)
            val shop = findSellShop(sellKey)
            ApiV1.target(request, shop.id)
            service.deleteSellShop(shop.id!!)
            log.info("API token {} ({}): sell shop {} deleted", principal.tokenId, principal.displayPrefix, shop.sellKey)
            linkedMapOf("sellKey" to shop.sellKey, "deleted" to true, "nextStep" to ApiV1InventoryController.REMOVAL_HINT)
        }

    @Transactional(readOnly = true)
    @GetMapping("/crafting/categories")
    fun categories(authentication: Authentication): Map<String, Any?> {
        requireCrafting(ApiV1.principal(authentication))
        val recipes = service.allRecipes().groupingBy { it.categoryKey }.eachCount()
        val list = service.allCategories()
        return linkedMapOf("count" to list.size, "categories" to list.map { categoryDto(it) + ("recipes" to (recipes[it.catKey] ?: 0)) })
    }

    @Transactional(readOnly = true)
    @GetMapping("/crafting/categories/{catKey}")
    fun category(authentication: Authentication, @PathVariable catKey: String): Map<String, Any?> {
        requireCrafting(ApiV1.principal(authentication))
        return categoryDto(findCategory(catKey))
    }

    @Transactional
    @PostMapping("/crafting/categories")
    fun createCategory(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireCrafting(principal)
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.CATEGORY_FIELDS)
        val saved = saveCategory(null, body)
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): crafting category {} created", principal.tokenId, principal.displayPrefix, saved.catKey)
        ResponseEntity.status(HttpStatus.CREATED).body(categoryDto(saved) + ("nextStep" to DRAFT_HINT))
    }

    @Transactional
    @PatchMapping("/crafting/categories/{catKey}")
    fun updateCategory(
        authentication: Authentication,
        @PathVariable catKey: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireCrafting(principal)
        val cat = findCategory(catKey)
        ApiV1.target(request, cat.id)
        val saved = saveCategory(cat.id, ApiV1InventoryFields.merge(ApiV1InventoryFields.categoryValues(cat), body, ApiV1InventoryFields.CATEGORY_FIELDS))
        log.info("API token {} ({}): crafting category {} updated", principal.tokenId, principal.displayPrefix, saved.catKey)
        categoryDto(saved) + ("nextStep" to DRAFT_HINT)
    }

    @Transactional
    @DeleteMapping("/crafting/categories/{catKey}")
    fun deleteCategory(authentication: Authentication, @PathVariable catKey: String, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireCrafting(principal)
            val cat = findCategory(catKey)
            ApiV1.target(request, cat.id)
            service.deleteCategory(cat.id!!)
            log.info("API token {} ({}): crafting category {} deleted", principal.tokenId, principal.displayPrefix, cat.catKey)
            linkedMapOf("catKey" to cat.catKey, "deleted" to true, "nextStep" to ApiV1InventoryController.REMOVAL_HINT)
        }

    private fun saveCategory(id: Long?, b: Map<String, Any?>): CraftCategory {
        val key = ApiV1InventoryFields.str(b, "catKey", required = true)!!
        val label = ApiV1InventoryFields.str(b, "label", required = true)!!
        return validated { service.saveCategory(id, key, label) }
    }

    @Transactional(readOnly = true)
    @GetMapping("/crafting/recipes")
    fun recipes(authentication: Authentication, @RequestParam(required = false) category: String?): Map<String, Any?> {
        requireCrafting(ApiV1.principal(authentication))
        val list = service.allRecipes().filter { category.isNullOrBlank() || it.categoryKey == category.trim() }
        return linkedMapOf("count" to list.size, "recipes" to list.map { recipeDto(it) })
    }

    @Transactional(readOnly = true)
    @GetMapping("/crafting/recipes/{id}")
    fun recipe(authentication: Authentication, @PathVariable id: Long): Map<String, Any?> {
        requireCrafting(ApiV1.principal(authentication))
        return recipeDto(findRecipe(id))
    }

    @Transactional
    @PostMapping("/crafting/recipes")
    fun createRecipe(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireCrafting(principal)
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.RECIPE_FIELDS)
        val form = ApiV1InventoryFields.recipeForm(body)
        val saved = validated { service.saveRecipe(null, form) }
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): recipe {} created", principal.tokenId, principal.displayPrefix, saved.id)
        ResponseEntity.status(HttpStatus.CREATED).body(recipeWritten(saved))
    }

    /** Ohne `ingredients` bleiben die Zutaten stehen; mit `ingredients` ersetzt die Liste alle. */
    @Transactional
    @PatchMapping("/crafting/recipes/{id}")
    fun updateRecipe(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireCrafting(principal)
        val recipe = findRecipe(id)
        ApiV1.target(request, id)
        val merged = ApiV1InventoryFields.merge(
            ApiV1InventoryFields.recipeValues(recipe, service.ingredients(recipe)), body, ApiV1InventoryFields.RECIPE_FIELDS,
        )
        val saved = validated { service.saveRecipe(id, ApiV1InventoryFields.recipeForm(merged)) }
        log.info("API token {} ({}): recipe {} updated", principal.tokenId, principal.displayPrefix, id)
        recipeWritten(saved)
    }

    @Transactional
    @DeleteMapping("/crafting/recipes/{id}")
    fun deleteRecipe(authentication: Authentication, @PathVariable id: Long, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireCrafting(principal)
            findRecipe(id)
            ApiV1.target(request, id)
            service.deleteRecipe(id)
            log.info("API token {} ({}): recipe {} deleted", principal.tokenId, principal.displayPrefix, id)
            linkedMapOf("id" to id, "deleted" to true, "nextStep" to ApiV1InventoryController.REMOVAL_HINT)
        }

    @Transactional(readOnly = true)
    @GetMapping("/crafting/workbenches")
    fun workbenches(authentication: Authentication): Map<String, Any?> {
        requireCrafting(ApiV1.principal(authentication))
        val list = service.allWorkbenches()
        return linkedMapOf("count" to list.size, "workbenches" to list.map(::workbenchDto))
    }

    @Transactional(readOnly = true)
    @GetMapping("/crafting/workbenches/{id}")
    fun workbench(authentication: Authentication, @PathVariable id: Long): Map<String, Any?> {
        requireCrafting(ApiV1.principal(authentication))
        return workbenchDto(findWorkbench(id))
    }

    @Transactional
    @PostMapping("/crafting/workbenches")
    fun createWorkbench(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireCrafting(principal)
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.WORKBENCH_FIELDS)
        val saved = saveWorkbench(null, body)
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): workbench {} created", principal.tokenId, principal.displayPrefix, saved.id)
        ResponseEntity.status(HttpStatus.CREATED).body(workbenchWritten(saved))
    }

    @Transactional
    @PatchMapping("/crafting/workbenches/{id}")
    fun updateWorkbench(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireCrafting(principal)
        val wb = findWorkbench(id)
        ApiV1.target(request, id)
        val saved = saveWorkbench(id, ApiV1InventoryFields.merge(ApiV1InventoryFields.workbenchValues(wb), body, ApiV1InventoryFields.WORKBENCH_FIELDS))
        log.info("API token {} ({}): workbench {} updated", principal.tokenId, principal.displayPrefix, id)
        workbenchWritten(saved)
    }

    @Transactional
    @DeleteMapping("/crafting/workbenches/{id}")
    fun deleteWorkbench(authentication: Authentication, @PathVariable id: Long, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireCrafting(principal)
            findWorkbench(id)
            ApiV1.target(request, id)
            service.deleteWorkbench(id)
            log.info("API token {} ({}): workbench {} deleted", principal.tokenId, principal.displayPrefix, id)
            linkedMapOf("id" to id, "deleted" to true, "nextStep" to ApiV1InventoryController.REMOVAL_HINT)
        }

    private fun saveWorkbench(id: Long?, b: Map<String, Any?>): CraftWorkbench {
        val label = ApiV1InventoryFields.str(b, "label", required = true)!!
        return validated {
            service.saveWorkbench(id, label, ApiV1InventoryFields.str(b, "coordsText"), ApiV1InventoryFields.lines(b, "jobs"),
                ApiV1InventoryFields.lines(b, "categories"), ApiV1InventoryFields.flag(b, "noCrime"), ApiV1InventoryFields.flag(b, "noState"))
        }
    }

    private fun requireShops(p: ApiPrincipal) = ApiV1.requireRight(p, "Shops verwalten") { it.canManageShops }
    private fun requireCrafting(p: ApiPrincipal) = ApiV1.requireRight(p, "Crafting verwalten") { it.canManageCrafting }

    private fun findShop(key: String): ShopDefinition =
        service.allShops().firstOrNull { it.shopKey == key.trim() } ?: notFound("Shop", key)
    private fun findSellShop(key: String): SellShop =
        service.allSellShops().firstOrNull { it.sellKey == key.trim() } ?: notFound("Ankauf-Shop", key)
    private fun findCategory(key: String): CraftCategory =
        service.allCategories().firstOrNull { it.catKey == key.trim() } ?: notFound("Kategorie", key)
    private fun findRecipe(id: Long): CraftRecipe = service.recipe(id) ?: notFound("Rezept", id)
    private fun findWorkbench(id: Long): CraftWorkbench = service.workbench(id) ?: notFound("Werkbank", id)

    private fun shopItemNames(s: ShopDefinition) = service.shopItems(s).map { it.itemName }

    private fun written(dto: Map<String, Any?>, itemNames: List<String>, extraWarnings: List<String> = emptyList()) =
        answers.written(dto, itemNames, extraWarnings)

    private fun recipeWritten(r: CraftRecipe): Map<String, Any?> {
        val names = listOf(r.itemName) + service.ingredients(r).map { it.itemName }
        val cat = if (service.allCategories().none { it.catKey == r.categoryKey }) {
            listOf("Kategorie „${r.categoryKey}“ gibt es nicht — das Rezept erscheint an keiner Werkbank.")
        } else emptyList()
        return written(recipeDto(r), names, cat)
    }

    private fun workbenchWritten(w: CraftWorkbench): Map<String, Any?> {
        val known = service.allCategories().map { it.catKey }.toSet()
        val missing = service.workbenchCategoryKeys(w).filter { it !in known }.map { "Kategorie „$it“ gibt es nicht." }
        return written(workbenchDto(w), emptyList(), missing)
    }

    private fun shopDto(s: ShopDefinition, withRawLua: Boolean): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to s.id).apply {
            putAll(ApiV1InventoryFields.shopValues(s, service.shopItems(s), withRawLua))
            if (!withRawLua && !s.rawLua.isNullOrBlank()) put("rawLuaHidden", true)
            put("publishState", s.publishState.name)
            put("createdAt", ApiV1.iso(s.createdAt))
            put("updatedAt", ApiV1.iso(s.updatedAt))
        }

    private fun categoryDto(c: CraftCategory): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to c.id) + ApiV1InventoryFields.categoryValues(c) + ("publishState" to c.publishState.name)

    private fun recipeDto(r: CraftRecipe): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to r.id) + ApiV1InventoryFields.recipeValues(r, service.ingredients(r)) +
            ("publishState" to r.publishState.name)

    private fun workbenchDto(w: CraftWorkbench): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to w.id) + ApiV1InventoryFields.workbenchValues(w) + ("publishState" to w.publishState.name)
}
