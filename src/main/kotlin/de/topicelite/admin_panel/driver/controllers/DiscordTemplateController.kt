package de.topicelite.admin_panel.driver.controllers

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.templates.TemplateKind
import de.topicelite.admin_panel.discord.templates.TemplateKinds
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.MessageTemplate
import de.topicelite.admin_panel.discord.templates.TemplateGroup
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.SettingCategory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDateTime
import de.topicelite.admin_panel.settings.AuditActor

/**
 * Settings → Discord → Vorlagen: one template per [TemplateKind] (Discord messages and game texts) and
 * [PanelLanguage], with placeholders and, for Discord, a preview. The editor shows one language at a time
 * (`?lang=<tag>`, tabs; default = the system language, whose version is the one sent).
 * Administrators only, like the rest of the Discord settings. Docs: `docs/discord.md`.
 */
@Controller
class DiscordTemplateController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val templates: DiscordTemplateService,
    private val settingsTabs: SettingsTabs,
    private val discordGateway: DiscordGateway,
    private val messages: PanelMessages,
) {
    /** [customized] = the languages with an own text; [updatedAt]/[updatedBy] = the latest change among them. */
    data class KindRow(val kind: TemplateKind, val customized: List<PanelLanguage>, val updatedAt: LocalDateTime?, val updatedBy: String?)

    /** A language tab of the editor. */
    data class LanguageTab(val language: PanelLanguage, val customized: Boolean, val active: Boolean, val sent: Boolean)

    data class GroupRows(val group: TemplateGroup, val rows: List<KindRow>)

    @GetMapping(BASE)
    fun list(model: Model, authentication: Authentication): String {
        val webUser = adminOrNull(authentication) ?: return NO_PERMISSION
        addFrame(model, webUser)
        model.addAttribute("groups", TemplateGroup.entries.map { group ->
            GroupRows(group, TemplateKinds.all.filter { it.group == group }.map { kind ->
                val customized = templates.customizedLanguages(kind)
                val change = customized.mapNotNull { templates.lastChange(kind, it) }.maxByOrNull { it.updatedAt ?: LocalDateTime.MIN }
                KindRow(kind, customized, change?.updatedAt, change?.updatedBy)
            })
        })
        return "settings/discord-templates"
    }

    @GetMapping("$BASE/{slug}")
    fun edit(
        @PathVariable slug: String,
        @RequestParam(name = "lang", required = false) lang: String?,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = adminOrNull(authentication) ?: return NO_PERMISSION
        val kind = TemplateKinds.fromSlug(slug) ?: return "redirect:$BASE"
        val sent = templates.language()
        val language = PanelLanguage.fromTag(lang) ?: sent
        addFrame(model, webUser)
        model.addAttribute("kind", kind)
        model.addAttribute("language", language)
        model.addAttribute("systemLanguage", sent)
        model.addAttribute("languageTabs", PanelLanguage.entries.map { LanguageTab(it, templates.isCustomized(kind, it), it == language, it == sent) })
        if (!model.containsAttribute("template")) model.addAttribute("template", templates.template(kind, language))
        model.addAttribute("customized", templates.isCustomized(kind, language))
        val samples = templates.sampleValues(kind, language)
        model.addAttribute("sampleValues", JSON.writeValueAsString(samples))
        model.addAttribute("placeholderList", JSON.writeValueAsString(placeholderList(kind, samples)))
        val self = discordGateway.guild()?.selfMember
        model.addAttribute("botName", self?.effectiveName ?: "Bot")
        model.addAttribute("botAvatar", self?.effectiveAvatarUrl.orEmpty())
        return "settings/discord-template"
    }

    @PostMapping("$BASE/{slug}")
    fun save(
        @PathVariable slug: String,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = adminOrNull(authentication) ?: return NO_PERMISSION
        val kind = TemplateKinds.fromSlug(slug) ?: return "redirect:$BASE"
        val language = PanelLanguage.fromTag(form["language"]) ?: return "redirect:$BASE/${kind.slug}"
        val template = templateFrom(form)
        val problems = templates.save(kind, language, template, actor(webUser))
        if (problems.isEmpty()) {
            redirectAttributes.addFlashAttribute("success", messages.get("template.flash.saved", inLanguage(kind, language)))
        } else {
            redirectAttributes.addFlashAttribute("errors", problems.map { messages.get(it) })
            redirectAttributes.addFlashAttribute("template", template)
        }
        return editor(kind, language)
    }

    @PostMapping("$BASE/{slug}/reset")
    fun reset(
        @PathVariable slug: String,
        @RequestParam(name = "language", required = false) lang: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = adminOrNull(authentication) ?: return NO_PERMISSION
        val kind = TemplateKinds.fromSlug(slug) ?: return "redirect:$BASE"
        val language = PanelLanguage.fromTag(lang) ?: return "redirect:$BASE/${kind.slug}"
        templates.reset(kind, language, actor(webUser))
        redirectAttributes.addFlashAttribute("success", messages.get("template.flash.reset", inLanguage(kind, language)))
        return editor(kind, language)
    }

    private fun editor(kind: TemplateKind, language: PanelLanguage) = "redirect:$BASE/${kind.slug}?lang=${language.tag}"

    /** „Spieler verwarnt (Deutsch)“ for the flash messages. */
    private fun inLanguage(kind: TemplateKind, language: PanelLanguage) =
        UiMessage("discord-templates.kind-in-language", UiMessage(kind.labelKey), UiMessage(language.labelKey))

    /**
     * The picker list of `static/js/placeholder-picker.js`: the same placeholders the save check allows
     * ([TemplateKind.placeholderNames]), described in the language of the request, with the preview's sample values.
     */
    private fun placeholderList(kind: TemplateKind, samples: Map<String, String>): List<Map<String, String>> =
        kind.placeholders.map {
            mapOf("name" to it.name, "description" to messages.get(it.descriptionKey), "sample" to (samples[it.name] ?: it.sample))
        }

    private fun templateFrom(form: Map<String, String>) = MessageTemplate(
        authorName = form["authorName"].orEmpty().trim(),
        title = form["title"].orEmpty().trim(),
        description = form["description"].orEmpty().replace("\r\n", "\n").trimEnd(),
        color = form["color"].orEmpty().trim(),
        thumbnailUrl = form["thumbnailUrl"].orEmpty().trim(),
        imageUrl = form["imageUrl"].orEmpty().trim(),
        footerText = form["footerText"].orEmpty().trim(),
        footerTimestamp = form["footerTimestamp"] != null,
    )

    private fun addFrame(model: Model, webUser: WebUser) {
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingCategory.DISCORD.slug)
    }

    private fun adminOrNull(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    private fun actor(webUser: WebUser): String = AuditActor.of(webUser)

    private companion object {
        const val BASE = "/settings/discord/templates"
        val JSON = jacksonObjectMapper()
    }
}
