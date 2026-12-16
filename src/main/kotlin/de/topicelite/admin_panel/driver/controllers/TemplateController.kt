package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.Template
import de.topicelite.admin_panel.enums.TemplateType
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.database.TemplateService
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.settings.AcePermissionTemplateService
import de.topicelite.admin_panel.services.settings.AceTemplateException
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
@RequestMapping("/templates")
class TemplateController(
    private val templateService: TemplateService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val acePermissionTemplateService: AcePermissionTemplateService,
    private val messages: PanelMessages,
    ) {

    @GetMapping("/sanctions")
    fun getTemplatesList(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canCreateAndEditTemplates) { return "redirect:/dashboard?NoPermissionTemplates" }
        model.addAttribute("user", webUser)

        val templateList = templateService.getAllByOrderByOrderAsc()
        model.addAttribute("templateList", templateList)
        model.addAttribute("templateTypes", TemplateType.entries)
        model.addAttribute("templateCreate", Template())

        return "templates/sanctions"
    }

    @PostMapping("/sanctions/create")
    fun postTemplateCreate(template : Template, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canCreateAndEditTemplates) { return "redirect:/dashboard?NoPermissionTemplates" }

        try {
            templateService.save(template)
            return "redirect:/templates/sanctions?successTemplateCreated"
        }catch (e: Exception){
            return "redirect:/templates/sanctions?errorTemplateCreated"
        }
    }

    @PostMapping("/sanctions/{id}/edit")
    fun postEditTemplate(@PathVariable id: String, template: Template, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canCreateAndEditTemplates) { return "redirect:/dashboard?NoPermissionTemplates" }

        return try {
            templateService.save(template)
            "redirect:/templates/sanctions?successTemplateSaved"
        }catch (e: Exception) {
            "redirect:/templates/sanctions?errorTemplateNotSaved"
        }
    }

    @PostMapping("/sanctions/{id}/delete")
    fun postDeleteTemplate(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canDeleteTemplates) { return "redirect:/templates/sanctions?NoPermissionDeleteTemplates" }

        return try {
            // Der Titel muss getippt werden. Die Sperre im Browser ist Bequemlichkeit,
            // diese Zeile ist die Sicherung.
            val template = templateService.getById(id)
            if (!ConfirmName.matches(confirmName, template.title)) {
                return "redirect:/templates/sanctions?errorConfirmNameMismatch"
            }

            templateService.deleteById(id)
            "redirect:/templates/sanctions?successTemplateDeleted"
        }catch (e: Exception) {
            "redirect:/templates/sanctions?errorTemplateNotDeleted"
        }
    }

    @GetMapping("/ace-permissions")
    fun listTemplates(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION
        model.addAttribute("webUser", webUser)
        model.addAttribute("canEdit", webUser.permissions.canManageFivemRights)
        model.addAttribute("templates", acePermissionTemplateService.getAll())
        return "templates/ace-permissions"
    }

    @PostMapping("/ace-permissions")
    fun createTemplate(
        @RequestParam name: String,
        @RequestParam ace: String,
        @RequestParam value: String,
        @RequestParam(required = false) description: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        return try {
            acePermissionTemplateService.create(name, ace, value, description)
            redirectAttributes.addFlashAttribute("success", messages.get("sanction-templates.ace.flash.created", name))
            "redirect:/templates/ace-permissions"
        } catch (e: AceTemplateException) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.problem))
            "redirect:/templates/ace-permissions"
        }
    }

    @PostMapping("/ace-permissions/{id}/delete")
    fun deleteTemplate(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION

        acePermissionTemplateService.delete(id)
        redirectAttributes.addFlashAttribute("success", messages.get("sanction-templates.ace.flash.deleted"))
        return "redirect:/templates/ace-permissions"
    }

}