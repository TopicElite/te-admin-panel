package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.handbook.HandbookPage
import de.topicelite.admin_panel.handbook.HandbookService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.server.ResponseStatusException
import java.util.Locale

/**
 * The user guide (`/docs`, `/docs/<page>`): the Markdown pages of the website's "User guide" tab, shipped in the
 * JAR and rendered by [HandbookService] in the reader's language. Pages the reader may not open show a notice
 * instead of the text; the former addresses `/docs/fivem`, `/docs/tools` and `/docs/admin` redirect to their
 * successors. Docs: `docs/contributing.md#documentation`.
 */
@Controller
@RequestMapping("/docs")
class DocsController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val handbookService: HandbookService,
) {
    @GetMapping
    fun index(model: Model, auth: Authentication, locale: Locale, response: HttpServletResponse): String =
        show(HandbookPage.INDEX, model, auth, locale, response)

    @GetMapping("/{slug:[a-z-]+}")
    fun page(@PathVariable slug: String, model: Model, auth: Authentication, locale: Locale, response: HttpServletResponse): String {
        HandbookPage.FORMER_SLUGS[slug]?.let { return "redirect:" + handbookService.pathOf(it) }
        val page = HandbookPage.find(slug)?.takeIf { it != HandbookPage.INDEX } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        return show(page, model, auth, locale, response)
    }

    private fun show(page: HandbookPage, model: Model, auth: Authentication, locale: Locale, response: HttpServletResponse): String {
        val user = discordOAuth2Service.getWebUser(auth)
        val ic = icPermissionGroupService.computeEffectivePermissions(user)
        val reader = handbookService.reader(user, ic)
        model.addAttribute("user", user)
        model.addAttribute("page", page)
        val view = handbookService.view(page, reader, ic, locale)
        if (view == null) {
            response.status = HttpStatus.FORBIDDEN.value()
            model.addAttribute("view", handbookService.view(HandbookPage.INDEX, reader, ic, locale))
            model.addAttribute("locked", true)
        } else {
            model.addAttribute("view", view)
            model.addAttribute("locked", false)
        }
        return "docs/page"
    }
}
