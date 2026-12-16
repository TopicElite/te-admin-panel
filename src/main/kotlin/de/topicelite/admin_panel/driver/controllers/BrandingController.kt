package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.branding.BrandingImage
import de.topicelite.admin_panel.branding.BrandingImageService
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.Resource
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.Duration
import de.topicelite.admin_panel.settings.AuditActor

/**
 * Uploaded images and accent colors, public because the login page needs them, and the upload forms of
 * the settings tab "Erscheinungsbild" (administrators). Docs: `docs/configuration.md`.
 */
@Controller
class BrandingController(
    private val branding: Branding,
    private val images: BrandingImageService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val messages: PanelMessages,
) {

    @GetMapping("/branding/theme.css")
    fun theme(): ResponseEntity<String> =
        ResponseEntity.ok().cacheControl(ONE_YEAR).contentType(TEXT_CSS).body(branding.themeCss())

    /** The sandbox policy keeps the file inert even when it is opened as a page. */
    @GetMapping("/branding/{fileName}")
    fun image(@PathVariable fileName: String): ResponseEntity<Resource> {
        val image = images.findInUse(fileName) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok()
            .cacheControl(ONE_YEAR)
            .contentType(image.format.mediaType)
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; sandbox")
            .body(FileSystemResource(image.path))
    }

    /** Browsers and link previews ask for this address without reading a page first. */
    @GetMapping("/favicon.ico")
    fun favicon(): String = "redirect:${branding.faviconUrl}"

    @PostMapping("/settings/appearance/images/{slug}")
    fun upload(
        @PathVariable slug: String,
        @RequestParam("image") file: MultipartFile,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = changeImage(slug, authentication) { image, actor ->
        val error = images.upload(image, file.bytes, actor)
        if (error == null) redirectAttributes.addFlashAttribute("success", messages.get("branding.image.saved", image.labelMessage))
        else redirectAttributes.addFlashAttribute("errors", listOf(messages.get("setting.invalid", image.labelMessage, error)))
    }

    @PostMapping("/settings/appearance/images/{slug}/reset")
    fun reset(
        @PathVariable slug: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = changeImage(slug, authentication) { image, actor ->
        images.reset(image, actor)
        redirectAttributes.addFlashAttribute("success", messages.get("branding.image.reset-done", image.labelMessage))
    }

    private fun changeImage(slug: String, authentication: Authentication, change: (BrandingImage, String) -> Unit): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        BrandingImage.bySlug(slug)?.let { change(it, actor(webUser)) }
        return "redirect:/settings/appearance"
    }

    private fun actor(webUser: WebUser): String = AuditActor.of(webUser)

    private companion object {
        val ONE_YEAR: CacheControl = CacheControl.maxAge(Duration.ofDays(365)).cachePublic()
        val TEXT_CSS: MediaType = MediaType.valueOf("text/css")
    }
}
