package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.inventory.images.ItemImages
import de.topicelite.admin_panel.services.fivem.ItemImageVersionService
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ModelAttribute

/**
 * Modellwerte, die jede Seite braucht: Adresse und Versionsnummer der Item-Bilder. Gilt auch für die Fehlerseite
 * (`PanelErrorController`): deshalb wirft hier nichts, auch nicht ohne Datenbank.
 */
@ControllerAdvice
class GlobalModelAttributes(
    private val itemImageVersionService: ItemImageVersionService,
    private val itemImages: ItemImages,
) {
    /**
     * `?v=` für Item-Bild-Adressen (Items-Seite, Charakter-/Fahrzeug-/Lager-Inventar). Günstig: der
     * Service liest den Bildordner höchstens einmal pro Minute.
     */
    @ModelAttribute("itemImageVersion")
    fun itemImageVersion(): Long = runCatching { itemImageVersionService.current() }.getOrDefault(0L)

    /** Wo der Browser Item-Bilder lädt, mit `/` am Ende (Einstellungen → Item-Bilder). Nur Einstellungen, kein Dateizugriff. */
    @ModelAttribute("itemImageBase")
    fun itemImageBase(): String = runCatching { itemImages.displayBase() }.getOrDefault(ItemImages.PANEL_BASE)
}
