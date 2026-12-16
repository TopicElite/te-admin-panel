package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.services.deploy.DeployRoute
import org.springframework.stereotype.Service

/**
 * The files of a deploy request from „Veröffentlichen“ (browser and `/api/v1/inventory/publish`). Items: the item
 * file, unless the target takes its items over the database route (they go through „Items in the game DB“
 * instead), plus the own files of the extensions that are on at the target. Every other area: its file, if the
 * source server has a path for it ([ItemFilePaths]). An empty list means: create no request.
 */
@Service
class InventoryPublishPaths(
    private val filePaths: ItemFilePaths,
    private val itemRoutes: ItemRoutes,
    private val extensionSettings: ItemExtensionSettings,
) {
    fun paths(file: InventoryFile, route: DeployRoute): List<String> = when (file) {
        InventoryFile.ITEMS -> listOfNotNull(filePaths.path(route, file).takeUnless { itemsViaDatabase(route) }) +
            extensionSettings.filePaths(route.target)
        else -> listOfNotNull(filePaths.path(route, file))
    }.filter { it.isNotBlank() }.distinct()

    /** The message when [paths] is empty for a file other than the items: switched off with `-`, or no path. */
    fun missingNote(file: InventoryFile, route: DeployRoute): UiMessage =
        filePaths.missingNote(file, route.source ?: route.target)

    /** The target takes its items from its game database: the item file is not part of a deploy request. */
    fun itemsViaDatabase(route: DeployRoute): Boolean = itemRoutes.usesDatabase(route.target)
}
