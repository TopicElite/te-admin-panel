package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.DRAFT_HINT
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository

/**
 * Answer after saving a shop, sell shop or crafting entry: the data, warnings for unknown items and categories
 * (they do not block, as in the browser) and the next step.
 */
class ApiV1WriteAnswers(private val itemRepository: ItemDefinitionRepository) {

    fun written(dto: Map<String, Any?>, itemNames: List<String>, extraWarnings: List<String> = emptyList()): Map<String, Any?> {
        val warnings = unknownItems(itemNames).map { "There is no item “$it” (list of items). In the game it will be missing without a message." } + extraWarnings
        return dto + linkedMapOf<String, Any?>("nextStep" to DRAFT_HINT).apply { if (warnings.isNotEmpty()) put("warnings", warnings) }
    }

    private fun unknownItems(names: List<String>): List<String> {
        val wanted = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (wanted.isEmpty()) return emptyList()
        val known = itemRepository.findAllNames().toSet()
        return wanted.filter { it !in known }
    }
}
