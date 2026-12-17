package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.enums.ChangelogCategory
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import de.topicelite.admin_panel.utils.ChangelogMarkdown
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class ChangelogController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val changelogRepository: ChangelogRepository,
    private val webUserService: WebUserService,
    private val changelogMarkdown: ChangelogMarkdown,
    private val messages: PanelMessages,
    private val settings: SettingsService,
) {

    @GetMapping("/changelog")
    fun list(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        model.addAttribute("webUser", webUser)
        model.addAttribute("canEdit", webUser.administrator)
        model.addAttribute("changelogs", changelogRepository.findAllByOrderByCreatedAtDescIdDesc())
        model.addAttribute("categories", ChangelogCategory.entries)
        model.addAttribute("language", readerLanguage())
        // Release notes are added at the start (ReleaseNotesImporter); when there are none (development build, or all
        // deleted) the empty page points to the release notes on GitHub.
        model.addAttribute("releasesUrl", "https://github.com/${settings.get(UpdateCheckSettings.REPOSITORY)}/releases")
        return "changelog/list"
    }

    /** Entries the web user has not seen yet — data source of the "new changes" popup. */
    @GetMapping("/changelog/unseen")
    @ResponseBody
    fun unseen(authentication: Authentication): List<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val language = readerLanguage()
        return changelogRepository.findByIdGreaterThanOrderByIdDesc(webUser.lastSeenChangelogId)
            .map {
                val text = it.textFor(language)
                mapOf(
                    "id" to it.id,
                    "title" to text.title,
                    "category" to messages.get(UiMessage(it.category.labelKey)),
                    "accentVar" to it.category.accentVar,
                    "version" to it.version,
                    "body" to text.body,
                    // Rendered here, not in JavaScript: a second Markdown conversion would drift from the first and
                    // would have to get the escaping right again. toHtml() escapes everything first, so the result may
                    // go into innerHTML. `body` stays raw for editing.
                    "bodyHtml" to changelogMarkdown.toHtml(text.body),
                )
            }
    }

    /** Marks everything as seen (popup button "Got it"). */
    @PostMapping("/changelog/seen")
    @ResponseBody
    fun markSeen(authentication: Authentication): Map<String, Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val webUserId = webUser.id ?: return mapOf("success" to false)
        val latestId = changelogRepository.findTopByOrderByIdDesc()?.id ?: 0
        webUserService.markChangelogsSeen(webUserId, latestId)
        return mapOf("success" to true)
    }

    @PostMapping("/changelog")
    fun create(
        @RequestParam title: String,
        @RequestParam category: String,
        @RequestParam(required = false, defaultValue = "") version: String,
        @RequestParam body: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        val parsedCategory = ChangelogCategory.entries.find { it.name == category } ?: ChangelogCategory.PANEL
        changelogRepository.save(
            Changelog(
                title = title.trim(),
                category = parsedCategory,
                version = version.trim(),
                body = body.trim(),
                authorName = webUser.user.username,
            )
        )
        redirectAttributes.addFlashAttribute("success", messages.get("deploy.panel-changelog.created", title.trim()))
        return "redirect:/changelog"
    }

    @PostMapping("/changelog/{id}/save")
    fun save(
        @PathVariable id: Long,
        @RequestParam title: String,
        @RequestParam category: String,
        @RequestParam(required = false, defaultValue = "") version: String,
        @RequestParam body: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        val entry = changelogRepository.findById(id).orElse(null) ?: return "redirect:/changelog"
        // The form showed the text in the reader's language, so the edit goes into that language only.
        entry.edit(readerLanguage(), title.trim(), body.trim())
        entry.category = ChangelogCategory.entries.find { it.name == category } ?: entry.category
        entry.version = version.trim()
        changelogRepository.save(entry)
        redirectAttributes.addFlashAttribute("success", messages.get("deploy.panel-changelog.saved"))
        return "redirect:/changelog"
    }

    @PostMapping("/changelog/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION

        changelogRepository.deleteById(id)
        redirectAttributes.addFlashAttribute("success", messages.get("deploy.panel-changelog.deleted"))
        return "redirect:/changelog"
    }

    private fun readerLanguage(): PanelLanguage =
        PanelLanguage.fromTag(LocaleContextHolder.getLocale().language) ?: PanelLanguage.DEFAULT
}
