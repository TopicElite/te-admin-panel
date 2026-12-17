package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.ItemFilePaths
import de.topicelite.admin_panel.inventory.ItemPublicationService
import de.topicelite.admin_panel.inventory.ItemRoutes
import de.topicelite.admin_panel.inventory.ResourceLoadCheck
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionState
import de.topicelite.admin_panel.repositories.CraftCategoryRepository
import de.topicelite.admin_panel.repositories.CraftIngredientRepository
import de.topicelite.admin_panel.repositories.CraftRecipeRepository
import de.topicelite.admin_panel.repositories.CraftWorkbenchRepository
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.repositories.SellItemRepository
import de.topicelite.admin_panel.repositories.SellShopRepository
import de.topicelite.admin_panel.repositories.ShopDefinitionRepository
import de.topicelite.admin_panel.repositories.ShopItemRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.Locale

/**
 * Generates the inventory Lua files (drafts included) and writes them to the dev server, where admins test the
 * changes in game. Dev → live then runs through the regular deploy request/transfer flow (DeployTransferService).
 *
 * The write itself (local or SSH, path traversal protection) lives in [LuaFileWriteService], shared with
 * `GarageLuaDeployService`.
 */
@Service
class ItemLuaDeployService(
    private val itemFilePaths: ItemFilePaths,
    private val luaGeneratorService: LuaGeneratorService,
    private val luaFileWriteService: LuaFileWriteService,
    private val itemDefinitionRepository: ItemDefinitionRepository,
    private val shopDefinitionRepository: ShopDefinitionRepository,
    private val shopItemRepository: ShopItemRepository,
    private val sellShopRepository: SellShopRepository,
    private val sellItemRepository: SellItemRepository,
    private val craftCategoryRepository: CraftCategoryRepository,
    private val craftRecipeRepository: CraftRecipeRepository,
    private val craftIngredientRepository: CraftIngredientRepository,
    private val craftWorkbenchRepository: CraftWorkbenchRepository,
    private val sellPriceSource: SellPriceSource,
    private val itemRoutes: ItemRoutes,
    private val itemPublicationService: ItemPublicationService,
    private val extensionSettings: ItemExtensionSettings,
) {
    private val logger = LoggerFactory.getLogger(ItemLuaDeployService::class.java)

    /**
     * Outcome of [regenerateDev]: [written] = at least one file went to the server or the items went into its
     * game database. [parts] are the sentences of the message, resolved by the caller in the language of the
     * request (the API in German, like its other texts).
     */
    data class DevWriteResult(val written: Boolean, val parts: List<UiMessage>) {
        constructor(written: Boolean, vararg parts: UiMessage) : this(written, parts.toList())

        fun text(messages: PanelMessages, locale: Locale? = null): String =
            parts.joinToString(" ") { if (locale == null) messages.get(it) else messages.get(it, locale) }

        companion object {
            /** The generator refused a value before the first write: nothing was written. */
            fun aborted(reason: String?): DevWriteResult =
                DevWriteResult(false, UiMessage("inventory.generate.aborted", reason.orEmpty()))
        }
    }

    /**
     * Generates all inventory Lua files (drafts included) and writes them to the dev server, locally or via SSH
     * depending on the server. Returns a result with a message; throws only `IllegalArgumentException` when the
     * generator refuses a value (not a number, code in a data block). All files are generated before the first
     * write, so nothing is written then.
     *
     * Paths come per server from [ItemFilePaths]: without a path (sell shops and crafting have no default) the file is
     * not sent, with a note. Before writing, [LuaFileWriteService.loadCheck] checks every file: if its resource is
     * missing on the server it is skipped (script not installed); if the resource does not load it, everything aborts.
     * When the work server uses the database route for items ([ItemRoutes]), the item file is not sent; instead
     * [ItemPublicationService] publishes the items into its game database. The result reports "written" only when
     * something actually reached the server.
     */
    fun regenerateDev(actor: String = "Panel"): DevWriteResult {
        val target = luaFileWriteService.target()
            ?: return DevWriteResult(false, UiMessage("inventory.generate.no-target"))

        val items = itemDefinitionRepository.findAll()
        val options = extensionSettings.outputOptions(target)
        val itemsLua = luaGeneratorService.generateOxItems(items, includeDrafts = true, options)
        val extensionStates = extensionSettings.states(target)
        val extensionFiles = generateExtensionFiles(extensionStates, items)
        val extensionNotes = lostExtensionValues(extensionStates, items, target.name)
        val itemsViaDatabase = itemRoutes.usesDatabase(target)
        val codeNotes = luaGeneratorService.withheldCode(items, options).takeIf { it.isNotEmpty() && !itemsViaDatabase }?.let { withheld ->
            UiMessage("inventory.generate.code-withheld", target.name, withheld.keys.sorted().joinToString())
        }
        val shopConfigs = shopConfigs()

        val generated = listOfNotNull((InventoryFile.ITEMS to itemsLua).takeUnless { itemsViaDatabase }) + shopConfigs.files
        val skipped = mutableListOf<UiMessage>()
        // Switched off with "-" is a choice, not a problem: said once, not under "Skipped".
        val off = mutableListOf<UiMessage>()
        val files = generated.mapNotNull { (file, content) ->
            val path = itemFilePaths.path(target, file)
            when {
                path != null -> path to content
                itemFilePaths.isOff(target, file) -> { off += ItemFilePaths.offNote(file, target); null }
                else -> { skipped += ItemFilePaths.noPathNote(file, target); null }
            }
        } + extensionFiles
        val writable = files.filter { (rel, _) ->
            when (val check = luaFileWriteService.loadCheck(target, rel)) {
                ResourceLoadCheck.Result.Loaded -> true
                is ResourceLoadCheck.Result.NoResource -> { skipped += check.message; false }
                is ResourceLoadCheck.Result.NotLoaded ->
                    return DevWriteResult(false, UiMessage("inventory.generate.aborted", check.message))
            }
        }
        val published = if (itemsViaDatabase) itemPublicationService.publish(target, null, "Auf Dev generieren", actor) else null
        val notes = skipped + extensionNotes + listOfNotNull(codeNotes)
        val tail = listOfNotNull(published?.let { UiMessage("inventory.generate.items-database", it.message) }) + off +
            (if (notes.isEmpty()) emptyList() else listOf(UiMessage("inventory.generate.skipped")) + notes)
        return try {
            for ((rel, content) in writable) luaFileWriteService.write(target, rel, content)
            logger.info(
                "Inventory Lua written ({} files, {} items, {} shops, {} sell shops, {} recipes) → {}",
                writable.size, items.size, shopConfigs.shops, shopConfigs.sellShops, shopConfigs.recipes, target.name,
            )
            val head = when {
                writable.isNotEmpty() -> UiMessage("inventory.generate.written", target.name, writable.joinToString { it.first })
                published?.ok == true -> UiMessage("inventory.generate.database-only", target.name)
                else -> UiMessage("inventory.generate.nothing-written", target.name)
            }
            val written = writable.isNotEmpty() || published?.ok == true
            DevWriteResult(written, listOf(head) + tail)
        } catch (e: Exception) {
            logger.error("Dev Lua write failed: {}", e.message, e)
            DevWriteResult(published?.ok == true, listOf(UiMessage("inventory.generate.write-failed", e.message.orEmpty())) + tail)
        }
    }

    /** Extensions with their own file, only those enabled on the work server. */
    private fun generateExtensionFiles(states: List<ItemExtensionState>, items: List<ItemDefinition>): List<Pair<String, String>> =
        states.filter { it.enabled && it.path != null }.mapNotNull { state ->
            state.extension.generate(luaGeneratorService, items, includeDrafts = true)?.let { state.path!! to it }
        }

    /**
     * Disabled extensions whose values get lost. Not a loss when another one covers their section (consume: ox or
     * esx_basicneeds).
     */
    private fun lostExtensionValues(states: List<ItemExtensionState>, items: List<ItemDefinition>, server: String): List<UiMessage> {
        val covered = states.filter { it.enabled }.flatMap { it.extension.sections }.toSet()
        return states.filter { !it.enabled && it.extension.sections.none(covered::contains) }.mapNotNull { state ->
            val count = items.count { state.extension.uses(it) }
            if (count == 0) null else UiMessage("inventory.generate.extension-lost", state.extension.key, server, count)
        }
    }

    private class ShopConfigs(val files: List<Pair<InventoryFile, String>>, val shops: Int, val sellShops: Int, val recipes: Int)

    /** Shops, sell shops and crafting, each with drafts. */
    private fun shopConfigs(): ShopConfigs {
        val shops = shopDefinitionRepository.findAll()
        val shopItemsMap = shops.associate { it.id!! to shopItemRepository.findByShopOrderBySortOrderAsc(it) }
        val shopsLua = luaGeneratorService.generateShops(shops, shopItemsMap, includeDrafts = true)

        val sellShops = sellShopRepository.findAll()
        val sellMap = sellShops.associate { it.id!! to sellItemRepository.findBySellShopOrderBySortOrderAsc(it) }
        val sellLua = luaGeneratorService.generateSellShops(sellShops, sellMap, includeDrafts = true,
            catalogPrices = sellPriceSource.generatorPrices())

        val cats = craftCategoryRepository.findAll()
        val recipes = craftRecipeRepository.findAll()
        val ingMap = recipes.associate { it.id!! to craftIngredientRepository.findByRecipeOrderBySortOrderAsc(it) }
        val workbenches = craftWorkbenchRepository.findAll()
        val craftLua = luaGeneratorService.generateCrafting(cats, recipes, ingMap, workbenches, includeDrafts = true)

        return ShopConfigs(
            listOf(
                InventoryFile.SHOPS to shopsLua,
                InventoryFile.SELLSHOPS to sellLua,
                InventoryFile.CRAFTING to craftLua,
            ),
            shops.size, sellShops.size, recipes.size,
        )
    }
}
