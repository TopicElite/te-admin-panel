package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.services.deploy.DeployRouteException
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.services.fivem.PriceActor
import de.topicelite.admin_panel.services.fivem.PriceWarningsException
import de.topicelite.admin_panel.services.fivem.SellPriceSource
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.InventoryPublishPaths
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.enums.SellCurrency
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.fivem.InventoryWorkflowService
import de.topicelite.admin_panel.services.fivem.ItemLuaDeployService
import de.topicelite.admin_panel.services.fivem.RecipeForm
import de.topicelite.admin_panel.services.fivem.SellForm
import de.topicelite.admin_panel.services.fivem.ShopCraftingService
import de.topicelite.admin_panel.services.fivem.ShopForm
import de.topicelite.admin_panel.services.fivem.ShopLineFormat
import de.topicelite.admin_panel.services.devserver.DevRestartTarget
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.beans.factory.ObjectProvider
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Shops (ox_inventory), sell shops and crafting of the inventory panel: pages, drafts, publishing and
 * "generate on dev". Restarting the dev server: [DevServerController].
 */
@Controller
class ShopCraftingController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val service: ShopCraftingService,
    private val itemLuaDeployService: ItemLuaDeployService,
    private val itemDefinitionRepository: ItemDefinitionRepository,
    private val deployRequestService: DeployRequestService,
    private val deployRoutes: DeployRoutes,
    private val publishPaths: InventoryPublishPaths,
    private val inventoryWorkflowService: InventoryWorkflowService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val sellPrices: SellPriceSource,
    moduleRestartTargets: ObjectProvider<DevRestartTarget>,
    messages: PanelMessages,
    roles: GameServerRoles,
) : InventoryControllerBase(messages, roles, moduleRestartTargets) {

    /** Jobliste für Job-Datalists (fällt bei DB-Problem auf leer zurück, damit die Seite lädt). */
    private fun jobNames() = runCatching { fiveMCharacterService.getAllJobs() }.getOrDefault(emptyList())

    /**
     * Raw-/Zusatz-Lua von Shops und Ankauf-Shops: dasselbe Recht wie bei Items (`canEditItemRawLua`).
     * Wird beim Speichern erneut geprüft — das Ausblenden im Template schützt nichts.
     */
    private fun canEditRawLua(webUser: WebUser): Boolean =
        webUser.permissions.canEditItemRawLua || webUser.administrator

    /** `NaN`/`Infinity` ergäben in der Lua eine Variable bzw. einen Laufzeitfehler, keine Zahl. */
    private fun String?.finiteDouble(): Double? = this?.toDoubleOrNull()?.takeIf { it.isFinite() }

    @GetMapping("/fivem/shops")
    fun shops(model: Model, authentication: Authentication, @RequestParam(required = false) selectedId: Long?): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        val selected = selectedId?.let { service.shop(it) }
        model.addAttribute("webUser", webUser)
        model.addAttribute("shops", service.allShops())
        model.addAttribute("selected", selected)
        model.addAttribute("itemsText", selected?.let { ShopLineFormat.shopItems(service.shopItems(it)) } ?: "")
        model.addAttribute("itemNames", itemDefinitionRepository.findAllNameLabels())
        model.addAttribute("jobNames", jobNames())
        model.addAttribute("testingShops", service.testingShops())
        model.addAttribute("testingRemovals", service.testingRemovals(RemovalScope.SHOP))
        model.addAttribute("canEditRawLua", canEditRawLua(webUser))
        return "inventory/shops"
    }

    @PostMapping("/fivem/shops")
    fun saveShop(
        @RequestParam(required = false) id: Long?, @RequestParam shopKey: String, @RequestParam label: String,
        @RequestParam(required = false) blipId: String?, @RequestParam(required = false) blipColour: String?,
        @RequestParam(required = false) blipScale: String?, @RequestParam(required = false) groupsText: String?,
        @RequestParam(required = false) locationsText: String?, @RequestParam(required = false) targetsText: String?,
        @RequestParam(required = false) modelText: String?, @RequestParam(required = false) rawLua: String?,
        @RequestParam(defaultValue = "") itemsText: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        val saved = service.saveShop(id, ShopForm(shopKey, label, blipId?.toIntOrNull(), blipColour?.toIntOrNull(),
            blipScale.finiteDouble(), groupsText, locationsText, targetsText, modelText, rawLua, itemsText),
            canEditRawLua(webUser))
        ra.addFlashAttribute("success", messages.get("inventory.shops.msg.saved", saved.shopKey, workshopName()))
        return "redirect:/fivem/shops?selectedId=${saved.id}"
    }

    @PostMapping("/fivem/shops/{id}/delete")
    fun deleteShop(@PathVariable id: Long, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        service.deleteShop(id); ra.addFlashAttribute("success", messages.get("inventory.shops.msg.deleted"))
        return "redirect:/fivem/shops"
    }

    @GetMapping("/fivem/sellshops")
    fun sellShops(model: Model, authentication: Authentication, @RequestParam(required = false) selectedId: Long?): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        val selected = selectedId?.let { service.sellShop(it) }
        model.addAttribute("webUser", webUser)
        model.addAttribute("shops", service.allSellShops())
        model.addAttribute("selected", selected)
        model.addAttribute("currencies", SellCurrency.entries)
        model.addAttribute("selectedCurrency", SellCurrency.of(selected?.currency))
        model.addAttribute("itemsText", selected?.let { ShopLineFormat.sellItems(service.sellItems(it)) } ?: "")
        model.addAttribute("itemNames", itemDefinitionRepository.findAllNameLabels())
        model.addAttribute("testingSells", service.testingSells())
        model.addAttribute("testingRemovals", service.testingRemovals(RemovalScope.SELL_SHOP))
        model.addAttribute("canEditRawLua", canEditRawLua(webUser))
        model.addAttribute("pricesLinked", sellPrices.linked)
        model.addAttribute("canEditPrices", sellPrices.mayEditPrices(webUser.permissions))
        return "inventory/sellshops"
    }

    @PostMapping("/fivem/sellshops")
    fun saveSellShop(
        @RequestParam(required = false) id: Long?, @RequestParam sellKey: String, @RequestParam label: String,
        @RequestParam(required = false) ped: String?, @RequestParam(required = false) coordsText: String?,
        @RequestParam(required = false) heading: String?, @RequestParam(required = false) scenario: String?,
        @RequestParam(defaultValue = "false") useBlip: Boolean, @RequestParam(required = false) currency: String?,
        @RequestParam(required = false) blipSprite: String?, @RequestParam(required = false) blipColor: String?,
        @RequestParam(required = false) blipScale: String?, @RequestParam(required = false) blipName: String?,
        @RequestParam(required = false) rawLua: String?, @RequestParam(defaultValue = "") itemsText: String,
        @RequestParam(required = false) economyComment: String?,
        @RequestParam(defaultValue = "false") economyConfirmed: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        val form = SellForm(sellKey, label, ped, coordsText, heading.finiteDouble(),
            scenario, useBlip, currency, blipSprite?.toIntOrNull(), blipColor?.toIntOrNull(),
            blipScale.finiteDouble(), blipName, rawLua, itemsText)
        // Mit Preis-Katalog (SellPriceSource) gehen die Preise als Katalog-Revision mit — Shop und Katalog in einer Transaktion.
        val actor = if (sellPrices.mayEditPrices(webUser.permissions))
            PriceActor(webUser.user.username, "discord:${webUser.user.discordIdLong}") else null
        val result = try {
            sellPrices.saveSellShop(id, form, canEditRawLua(webUser), actor, economyComment, economyConfirmed)
        } catch (e: PriceWarningsException) {
            ra.addFlashAttribute("error", messages.get("inventory.sellshops.error.catalog", e.warnings.joinToString(" ")))
            return "redirect:/fivem/sellshops" + (id?.let { "?selectedId=$it" } ?: "")
        }
        val saved = result.shop
        val note = when {
            result.revisionId != null -> " " + messages.get("inventory.sellshops.msg.catalog-revision", result.revisionId.toString())
            result.keptCatalogPrices > 0 -> " " + messages.get("inventory.sellshops.msg.catalog-kept", result.keptCatalogPrices)
            else -> ""
        }
        ra.addFlashAttribute("success", messages.get("inventory.sellshops.msg.saved", saved.sellKey, workshopName()) + note)
        return "redirect:/fivem/sellshops?selectedId=${saved.id}"
    }

    @PostMapping("/fivem/sellshops/{id}/delete")
    fun deleteSellShop(@PathVariable id: Long, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        service.deleteSellShop(id); ra.addFlashAttribute("success", messages.get("inventory.sellshops.msg.deleted"))
        return "redirect:/fivem/sellshops"
    }

    @GetMapping("/fivem/crafting")
    fun crafting(
        model: Model, authentication: Authentication,
        @RequestParam(required = false) recipeId: Long?, @RequestParam(required = false) categoryId: Long?,
        @RequestParam(required = false) workbenchId: Long?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        val recipe = recipeId?.let { service.recipe(it) }
        val category = categoryId?.let { service.category(it) }
        val workbench = workbenchId?.let { service.workbench(it) }
        val categories = service.allCategories()
        val recipes = service.allRecipes()
        val workbenches = service.allWorkbenches()
        model.addAttribute("webUser", webUser)
        model.addAttribute("categories", categories)
        model.addAttribute("recipes", recipes)
        // Rezepte je Kategorie-Key (für gruppierte Ansicht); "" = ohne passende Kategorie
        model.addAttribute("recipesByCat", recipes.groupBy { it.categoryKey })
        model.addAttribute("recipeCountByCat", recipes.groupingBy { it.categoryKey }.eachCount())
        val catKeys = categories.map { it.catKey }.toSet()
        model.addAttribute("uncategorizedRecipes", recipes.filter { it.categoryKey !in catKeys })
        // Zutaten-Text je Rezept (fürs Inline-Editieren im Accordion)
        model.addAttribute("ingByRecipe", recipes.associate { it.id!! to ShopLineFormat.ingredients(service.ingredients(it)) })
        // Werkbänke je Kategorie-Key (Anzeige „welche Werkbänke bieten diese Kategorie")
        model.addAttribute("wbByCat", categories.associate { c ->
            c.catKey to workbenches.filter { wb -> service.workbenchCategoryKeys(wb).contains(c.catKey) }.map { it.label }.joinToString(", ")
        })
        model.addAttribute("workbenchCountByCat", categories.associate { c ->
            c.catKey to workbenches.count { wb -> service.workbenchCategoryKeys(wb).contains(c.catKey) }
        })
        model.addAttribute("workbenches", workbenches)
        model.addAttribute("wbCats", workbenches.associate { it.id!! to service.workbenchCategoryKeys(it).joinToString(", ") })
        model.addAttribute("wbJobs", workbenches.associate { wb ->
            wb.id!! to (wb.jobsText?.lineSequence()?.map { it.trim() }?.filter { it.isNotBlank() }?.joinToString(", ") ?: "")
        })
        model.addAttribute("selectedRecipe", recipe)
        model.addAttribute("selectedCategory", category)
        model.addAttribute("selectedWorkbench", workbench)
        model.addAttribute("ingredientsText", recipe?.let { ShopLineFormat.ingredients(service.ingredients(it)) } ?: "")
        model.addAttribute("itemNames", itemDefinitionRepository.findAllNameLabels())
        model.addAttribute("jobNames", jobNames())
        model.addAttribute("testingCats", service.testingCategories())
        model.addAttribute("testingRecipes", service.testingRecipes())
        model.addAttribute("testingWorkbenches", service.testingWorkbenches())
        model.addAttribute("testingRemovals", service.testingRemovals(RemovalScope.CRAFTING))
        return "inventory/crafting"
    }

    @PostMapping("/fivem/crafting/workbench")
    fun saveWorkbench(
        @RequestParam(required = false) id: Long?, @RequestParam label: String,
        @RequestParam(required = false) coordsText: String?, @RequestParam(required = false) jobsText: String?,
        @RequestParam(required = false) categoriesText: String?, @RequestParam(defaultValue = "false") noCrime: Boolean,
        @RequestParam(defaultValue = "false") noState: Boolean, authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        val saved = service.saveWorkbench(id, label, coordsText, jobsText, categoriesText, noCrime, noState)
        ra.addFlashAttribute("success", messages.get("inventory.crafting.msg.workbench-saved", saved.label, workshopName()))
        return "redirect:/fivem/crafting?workbenchId=${saved.id}"
    }

    @PostMapping("/fivem/crafting/workbench/{id}/delete")
    fun deleteWorkbench(@PathVariable id: Long, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        service.deleteWorkbench(id); ra.addFlashAttribute("success", messages.get("inventory.crafting.msg.workbench-deleted"))
        return "redirect:/fivem/crafting"
    }

    @PostMapping("/fivem/crafting/category")
    fun saveCategory(
        @RequestParam(required = false) id: Long?, @RequestParam catKey: String, @RequestParam label: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        val saved = service.saveCategory(id, catKey, label)
        ra.addFlashAttribute("success", messages.get("inventory.crafting.msg.category-saved", saved.catKey, workshopName()))
        return "redirect:/fivem/crafting?categoryId=${saved.id}"
    }

    @PostMapping("/fivem/crafting/category/{id}/delete")
    fun deleteCategory(@PathVariable id: Long, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        service.deleteCategory(id); ra.addFlashAttribute("success", messages.get("inventory.crafting.msg.category-deleted"))
        return "redirect:/fivem/crafting"
    }

    @PostMapping("/fivem/crafting/recipe")
    fun saveRecipe(
        @RequestParam(required = false) id: Long?, @RequestParam categoryKey: String, @RequestParam itemName: String,
        @RequestParam label: String, @RequestParam(required = false) amount: String?,
        @RequestParam(required = false) amountMin: String?, @RequestParam(required = false) amountMax: String?,
        @RequestParam(required = false) time: String?, @RequestParam(required = false) successRate: String?,
        @RequestParam(defaultValue = "") ingredientsText: String, authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        val saved = service.saveRecipe(id, RecipeForm(categoryKey, itemName, label, amount?.toIntOrNull(),
            amountMin?.toIntOrNull(), amountMax?.toIntOrNull(), time?.toIntOrNull(), successRate?.toIntOrNull(), ingredientsText))
        ra.addFlashAttribute("success", messages.get("inventory.crafting.msg.recipe-saved", saved.itemName, workshopName()))
        return "redirect:/fivem/crafting?recipeId=${saved.id}"
    }

    @PostMapping("/fivem/crafting/recipe/{id}/delete")
    fun deleteRecipe(@PathVariable id: Long, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        service.deleteRecipe(id); ra.addFlashAttribute("success", messages.get("inventory.crafting.msg.recipe-deleted"))
        return "redirect:/fivem/crafting"
    }

    @PostMapping("/fivem/shops/publish")
    fun publishShops(@RequestParam changelogMessage: String, @RequestParam(required = false) devNote: String?,
                     @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
                     authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        val request = PublishRequest(changelogMessage, devNote, changelogInternal, InventoryFile.SHOPS)
        return publish(webUser, ra, "/fivem/shops", request, "inventory.shops.msg.published") { service.publishShops() }
    }

    @PostMapping("/fivem/sellshops/publish")
    fun publishSells(@RequestParam changelogMessage: String, @RequestParam(required = false) devNote: String?,
                     @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
                     authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops) return NO_PERMISSION
        val request = PublishRequest(changelogMessage, devNote, changelogInternal, InventoryFile.SELLSHOPS)
        return publish(webUser, ra, "/fivem/sellshops", request, "inventory.sellshops.msg.published") { service.publishSells() }
    }

    @PostMapping("/fivem/crafting/publish")
    fun publishCrafting(@RequestParam changelogMessage: String, @RequestParam(required = false) devNote: String?,
                     @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
                     authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCrafting) return NO_PERMISSION
        val request = PublishRequest(changelogMessage, devNote, changelogInternal, InventoryFile.CRAFTING)
        return publish(webUser, ra, "/fivem/crafting", request, "inventory.crafting.msg.published") { service.publishCrafting() }
    }

    private data class PublishRequest(val changelogMessage: String, val devNote: String?, val internal: Boolean, val file: InventoryFile)

    /**
     * Publish = everything in TESTING becomes PUBLISHED plus a deploy request for the file of [PublishRequest.file]. Checks the
     * changelog lines and the deploy route first; with nothing to publish no request is created.
     */
    private fun publish(webUser: WebUser, ra: RedirectAttributes, page: String, request: PublishRequest, successKey: String, action: () -> Int): String {
        val back = "redirect:$page"
        ChangelogLines.problemMessage(request.changelogMessage)?.let { ra.addFlashAttribute("error", messages.get(it)); return back }
        val route = try { deployRoutes.publishing() } catch (e: DeployRouteException) { ra.addFlashAttribute("error", messages.get(e.ui)); return back }
        // Without a path on the source server the file was never generated there: no request, nothing to REVIEW.
        val paths = publishPaths.paths(request.file, route)
        if (paths.isEmpty()) {
            ra.addFlashAttribute("error", messages.get(publishPaths.missingNote(request.file, route)))
            return back
        }
        val count = action()
        if (count == 0) { ra.addFlashAttribute("error", messages.get("inventory.publish.nothing", workshopName())); return back }
        deployRequestService.createRequest(paths.joinToString("\n"), request.changelogMessage, request.devNote,
            DeployCategory.SCRIPT, DeployChangeType.CHANGED, webUser, route, visibility = ChangelogVisibility.of(request.internal))
        ra.addFlashAttribute("success", messages.get(successKey, count))
        Flash.successLink("/deploy", "nav.deploy")
        return back
    }

    @PostMapping("/fivem/regenerate")
    fun regenerate(
        @RequestParam(defaultValue = "/fivem/shops") back: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageShops && !webUser.permissions.canManageCrafting) {
            return NO_PERMISSION
        }
        // An invalid number or code in a data field stops before the first write, nothing is half written.
        val result = try {
            itemLuaDeployService.regenerateDev()
        } catch (e: IllegalArgumentException) {
            ItemLuaDeployService.DevWriteResult.aborted(e.message)
        }
        if (result.written) inventoryWorkflowService.markAllTesting()
        ra.addFlashAttribute(if (result.written) "success" else "error", result.text(messages))
        return "redirect:${safeOrigin(back)}"
    }
}
