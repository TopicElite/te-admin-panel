package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.inventory.images.ItemImages
import de.topicelite.admin_panel.services.fivem.ItemImageVersionService
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ModelAttribute

/**
 * Model values every page needs: address and version of the item images. Also used by the error page
 * (`PanelErrorController`), so nothing here throws, not even without a database.
 */
@ControllerAdvice
class GlobalModelAttributes(
    private val itemImageVersionService: ItemImageVersionService,
    private val itemImages: ItemImages,
) {
    /**
     * `?v=` for item image addresses (items page, character/vehicle/stash inventory). Cheap: the
     * service reads the image folder at most once per minute.
     */
    @ModelAttribute("itemImageVersion")
    fun itemImageVersion(): Long = runCatching { itemImageVersionService.current() }.getOrDefault(0L)

    /** Where the browser loads item images from, ending in `/` (Settings → Item images). Settings only, no file access. */
    @ModelAttribute("itemImageBase")
    fun itemImageBase(): String = runCatching { itemImages.displayBase() }.getOrDefault(ItemImages.PANEL_BASE)
}
