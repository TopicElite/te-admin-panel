package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.images.ItemImageCheck
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.CheckResult
import de.topicelite.admin_panel.settings.IntegrationCheck
import de.topicelite.admin_panel.settings.SettingCategory
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * "Verbindung testen" on the settings tab "Item-Bilder" (`POST /settings/item-images/test`): loads the test
 * image from the chosen source. Administrators only, like the settings. The tab itself is `SettingsController`.
 */
@Controller
class ItemImageSettingsController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val check: ItemImageCheck,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @PostMapping("/settings/item-images/test")
    fun test(authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        if (!discordOAuth2Service.getWebUser(authentication).administrator) return NO_PERMISSION
        val results = try {
            check.run()
        } catch (e: Exception) {
            log.warn("Item image check failed: {}", e.message)
            listOf(CheckResult(UiMessage("integration.check.item-images.test"), false, UiMessage(IntegrationCheck.TECHNICAL_ERROR, e.message ?: e.javaClass.simpleName)))
        }
        redirectAttributes.addFlashAttribute("checks", ArrayList(results))
        return "redirect:/settings/" + SettingCategory.ITEM_IMAGES.slug
    }
}
