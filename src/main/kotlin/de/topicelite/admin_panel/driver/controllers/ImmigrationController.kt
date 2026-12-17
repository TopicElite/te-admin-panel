package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameschema.GameFeature
import de.topicelite.admin_panel.gameschema.GameFeatures
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class ImmigrationController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val immigrationService: ImmigrationService,
    private val gameFeatures: GameFeatures,
    private val messages: PanelMessages,
) {

    @GetMapping("/immigration")
    fun getImmigrationPage(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canWhitelist) {
            return "redirect:/dashboard?NoPermissionImmigration"
        }

        model.addAttribute("webUser", webUser)
        // Without a mapping for the immigration entity: a hint instead of an error, the live list from te_bridge still works
        model.addAttribute("featureGap", gameFeatures.gap(GameFeature.IMMIGRATION))

        val pendingChars = try { immigrationService.getPendingChars() } catch (_: Exception) { emptyList() }
        model.addAttribute("pendingChars", pendingChars)

        val recentLogs = immigrationService.getRecentLogs(50)
        model.addAttribute("recentLogs", recentLogs)

        val onDutyAdmins = try { immigrationService.getOnDutyAdmins() } catch (_: Exception) { emptyList() }
        model.addAttribute("onDutyAdmins", onDutyAdmins)

        // Counters straight from the already loaded lists — consistent with the tables
        // below without repeating the queries.
        model.addAttribute("liveInfo", ImmigrationService.LiveInfo(
            immigration = pendingChars.size,
            duty = onDutyAdmins.size,
        ))

        model.addAttribute("adminOnline", webUser.user.fiveMUser?.activeId != null)

        return "immigration/index"
    }

    @PostMapping("/immigration/process")
    fun postImmigrationProcess(
        @RequestParam targetSrc: String,
        @RequestParam(required = false, defaultValue = "") note: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canWhitelist) {
            return "redirect:/dashboard?NoPermissionImmigration"
        }

        val result = immigrationService.triggerImmigration(webUser, targetSrc, note)

        if (result.success) {
            redirectAttributes.addFlashAttribute("success", messages.get("immigration.admitted"))
        } else {
            val code = result.errorCode ?: "failed"
            // Unknown codes (the script's text) are shown as delivered
            val reason = messages.get(UiMessage("immigration.error.$code", fallback = code))
            redirectAttributes.addFlashAttribute("error", messages.get("immigration.admit-failed", reason))
        }
        return "redirect:/immigration"
    }
}
