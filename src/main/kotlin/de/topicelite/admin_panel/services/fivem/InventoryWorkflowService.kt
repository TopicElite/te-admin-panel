package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.inventory.ItemFilePaths
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.repositories.CraftCategoryRepository
import de.topicelite.admin_panel.repositories.CraftRecipeRepository
import de.topicelite.admin_panel.repositories.CraftWorkbenchRepository
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.repositories.SellShopRepository
import de.topicelite.admin_panel.repositories.ShopDefinitionRepository
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Workflow-Übergänge, die alle Inventar-Typen betreffen:
 *  - „Auf Dev generieren"  → DRAFT → TESTING (alles Generierte ist jetzt auf Dev).
 *  - Deploy-Transfer fertig → REVIEW → PUBLISHED (live).
 * Gemerkte Löschungen ([PendingRemovalService]) laufen mit; nach dem Transfer werden sie entfernt.
 */
@Service
class InventoryWorkflowService(
    private val itemRepo: ItemDefinitionRepository,
    private val shopRepo: ShopDefinitionRepository,
    private val sellRepo: SellShopRepository,
    private val catRepo: CraftCategoryRepository,
    private val recipeRepo: CraftRecipeRepository,
    private val workbenchRepo: CraftWorkbenchRepository,
    private val itemFilePaths: ItemFilePaths,
    private val pendingRemovalService: PendingRemovalService,
    private val extensionSettings: ItemExtensionSettings,
) {
    /** Alle DRAFT → TESTING (nach dem Schreiben auf Dev). */
    @Transactional
    fun markAllTesting(): Int =
        promote(PublishState.DRAFT, PublishState.TESTING) + pendingRemovalService.markTesting(RemovalScope.INVENTORY)

    /** Alle REVIEW → PUBLISHED (nach erfolgreichem Prod-Transfer). */
    @Transactional
    fun markAllPublished(): Int =
        promote(PublishState.REVIEW, PublishState.PUBLISHED) + pendingRemovalService.clearPublished(RemovalScope.INVENTORY)

    private fun promote(from: PublishState, to: PublishState): Int {
        var n = 0
        itemRepo.findAllByPublishState(from).forEach { it.publishState = to; itemRepo.save(it); n++ }
        shopRepo.findAll().filter { it.publishState == from }.forEach { it.publishState = to; shopRepo.save(it); n++ }
        sellRepo.findAll().filter { it.publishState == from }.forEach { it.publishState = to; sellRepo.save(it); n++ }
        catRepo.findAll().filter { it.publishState == from }.forEach { it.publishState = to; catRepo.save(it); n++ }
        recipeRepo.findAll().filter { it.publishState == from }.forEach { it.publishState = to; recipeRepo.save(it); n++ }
        workbenchRepo.findAll().filter { it.publishState == from }.forEach { it.publishState = to; workbenchRepo.save(it); n++ }
        return n
    }

    /** Prüft, ob eine Deploy-Anfrage (per filePaths) eine Inventar-Veröffentlichung ist. */
    fun isInventoryDeploy(filePaths: String?): Boolean {
        if (filePaths.isNullOrBlank()) return false
        val invPaths = itemFilePaths.allPaths() + extensionSettings.allPaths()
        return invPaths.any { it.isNotBlank() && filePaths.contains(it) }
    }
}
