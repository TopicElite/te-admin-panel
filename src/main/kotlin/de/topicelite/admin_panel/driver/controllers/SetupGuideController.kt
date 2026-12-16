package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.onboarding.SetupGuide
import de.topicelite.admin_panel.onboarding.SetupGuideReturn
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * `/settings/guide`: the setup guide (overview with summary, one page per step). Owners and admins,
 * like the settings. The steps' forms post to the settings endpoints themselves; only skipping and
 * hiding live here. Docs: `docs/setup-guide.md`.
 */
@Controller
@RequestMapping(SetupGuide.PATH)
class SetupGuideController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val guide: SetupGuide,
    private val settingsTabs: SettingsTabs,
    private val messages: PanelMessages,
) {
    @GetMapping
    fun overview(model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        frame(model, webUser)
        model.addAttribute("progress", guide.progress())
        model.addAttribute("guideHidden", guide.isHidden())
        return "settings/guide"
    }

    @GetMapping("/{key}")
    fun step(@PathVariable key: String, model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val progress = guide.progress()
        val entry = progress.find(key) ?: return OVERVIEW
        frame(model, webUser)
        model.addAttribute("progress", progress)
        model.addAttribute("entry", entry)
        model.addAttribute("previous", progress.before(key))
        model.addAttribute("following", progress.after(key))
        model.addAttribute("readOnly", !guide.mayChange(entry.step, webUser))
        model.addAttribute("guideStep", key)
        model.addAttribute("guideParameter", SetupGuideReturn.PARAMETER)
        model.addAttribute("shownFieldsParameter", SettingsController.SHOWN_FIELDS)
        entry.step.addTo(model)
        return "settings/guide-step"
    }

    @PostMapping("/{key}/skip")
    fun skip(@PathVariable key: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        if (!guide.skip(key, webUser)) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("guide.skip.owners-only")))
            return stepPath(key)
        }
        val following = guide.progress().after(key) ?: return OVERVIEW
        return stepPath(following.step.key)
    }

    @PostMapping("/{key}/resume")
    fun resume(@PathVariable key: String, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        guide.resume(key, webUser)
        return stepPath(key)
    }

    @PostMapping("/hide")
    fun hide(authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        guide.setHidden(true, webUser)
        redirectAttributes.addFlashAttribute("success", messages.get("guide.hidden"))
        return OVERVIEW
    }

    @PostMapping("/show")
    fun show(authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        guide.setHidden(false, webUser)
        redirectAttributes.addFlashAttribute("success", messages.get("guide.shown"))
        return OVERVIEW
    }

    private fun frame(model: Model, webUser: WebUser) {
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingsTabs.GUIDE)
    }

    private fun administrator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    private fun stepPath(key: String) = "redirect:${SetupGuide.PATH}/$key"

    private companion object {
        const val OVERVIEW = "redirect:${SetupGuide.PATH}"
    }
}
