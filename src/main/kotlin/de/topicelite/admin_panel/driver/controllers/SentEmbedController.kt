package de.topicelite.admin_panel.driver.controllers

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import de.topicelite.admin_panel.discord.services.SentEmbedService
import de.topicelite.admin_panel.discord.services.SentEmbedService.Outcome
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody

/**
 * „Gesendete Embeds": Liste, Bearbeiten, Neu senden und Import alter Bot-Posts.
 * Teilt sich das Präfix `/embed` mit dem [EmbedBuilderController]; der Builder-Preload
 * (`/embed?sentId=`) liegt dort.
 *
 * Seitenzugriff wie der Builder; was jemand sieht und ändern darf, entscheidet der
 * [SentEmbedService] je Kanal.
 */
@Controller
@RequestMapping("/embed")
class SentEmbedController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val sentEmbedService: SentEmbedService,
    private val messages: PanelMessages,
) {

    private fun hasPageAccess(webUser: WebUser): Boolean =
        webUser.administrator
            || webUser.permissions.canUseEmbedBuilder
            || webUser.permissions.canManageEmbedPermissions
            || webUser.permissions.canManageDeployRequests

    @GetMapping("/sent")
    fun sentPage(
        authentication: Authentication,
        model: Model,
        @RequestParam(required = false) source: String?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return NO_PERMISSION
        val sourceFilter = source?.let { s -> SentEmbedSource.entries.firstOrNull { it.name.equals(s, ignoreCase = true) } }
        model.addAttribute("webUser", webUser)
        model.addAttribute("sentEmbeds", sentEmbedService.listForUser(webUser, sourceFilter))
        model.addAttribute("importChannels", sentEmbedService.getImportChannels(webUser))
        model.addAttribute("sourceFilter", sourceFilter?.name)
        return "embed/sent"
    }

    @PutMapping("/api/sent/{id}")
    @ResponseBody
    fun updateSent(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: UpdateSentRequest,
    ): ResponseEntity<Map<String, Any>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return forbidden()
        val payloadJson = body.payloadJson?.takeIf { it.isNotBlank() }
            ?: return ResponseEntity.badRequest().body(mapOf("error" to messages.get("embed.error.no-content")))
        return when (val result = sentEmbedService.update(id, payloadJson, body.title, webUser)) {
            is Outcome.Ok -> ResponseEntity.ok(mapOf("status" to "ok", "messageUrl" to result.value))
            is Outcome.Fail -> fail(result)
        }
    }

    /** Nur aus der Liste entfernen — die Nachricht in Discord bleibt. */
    @DeleteMapping("/api/sent/{id}")
    @ResponseBody
    fun removeSent(
        authentication: Authentication,
        @PathVariable id: Long,
    ): ResponseEntity<Map<String, Any>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return forbidden()
        return when (val result = sentEmbedService.remove(id, webUser)) {
            is Outcome.Ok -> ResponseEntity.ok(mapOf("status" to "ok"))
            is Outcome.Fail -> fail(result)
        }
    }

    /** Nach 410: neu senden. Body optional — ohne `payloadJson` wird der gespeicherte Stand gesendet. */
    @PostMapping("/api/sent/{id}/repost")
    @ResponseBody
    fun repostSent(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody(required = false) body: UpdateSentRequest?,
    ): ResponseEntity<Map<String, Any>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return forbidden()
        return when (val result = sentEmbedService.repost(id, body?.payloadJson, body?.title, webUser)) {
            is Outcome.Ok -> ResponseEntity.ok(mapOf("status" to "ok", "messageUrl" to result.value))
            is Outcome.Fail -> fail(result)
        }
    }

    @PostMapping("/api/import/preview-link")
    @ResponseBody
    fun previewLink(
        authentication: Authentication,
        @RequestBody body: PreviewLinkRequest,
    ): ResponseEntity<Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return ResponseEntity.status(403).body(mapOf("error" to messages.get("embed.error.forbidden")))
        return when (val result = sentEmbedService.previewLink(body.link, webUser)) {
            is Outcome.Ok -> ResponseEntity.ok(result.value)
            is Outcome.Fail -> ResponseEntity.status(result.status).body(mapOf("error" to messages.get(result.error)))
        }
    }

    @GetMapping("/api/import/scan")
    @ResponseBody
    fun scanChannel(
        authentication: Authentication,
        @RequestParam channelId: String,
        @RequestParam(required = false) limit: Int?,
    ): ResponseEntity<Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return ResponseEntity.status(403).body(mapOf("error" to messages.get("embed.error.forbidden")))
        val channel = channelId.toLongOrNull()
            ?: return ResponseEntity.badRequest().body(mapOf("error" to messages.get("embed.error.invalid-channel")))
        return when (val result = sentEmbedService.scanChannel(channel, limit ?: SentEmbedService.DEFAULT_SCAN, webUser)) {
            is Outcome.Ok -> ResponseEntity.ok(result.value)
            is Outcome.Fail -> ResponseEntity.status(result.status).body(mapOf("error" to messages.get(result.error)))
        }
    }

    @PostMapping("/api/import")
    @ResponseBody
    fun importMessages(
        authentication: Authentication,
        @RequestBody body: ImportRequest,
    ): ResponseEntity<Map<String, Any>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasPageAccess(webUser)) return forbidden()
        val channelId = body.channelId.toLongOrNull()
            ?: return ResponseEntity.badRequest().body(mapOf("error" to messages.get("embed.error.invalid-channel")))
        val messageIds = body.messageIds.mapNotNull { it.toLongOrNull() }
        return when (val result = sentEmbedService.importMessages(channelId, messageIds, webUser)) {
            is Outcome.Ok -> ResponseEntity.ok(mapOf("imported" to result.value))
            is Outcome.Fail -> fail(result)
        }
    }

    private fun forbidden(): ResponseEntity<Map<String, Any>> =
        ResponseEntity.status(403).body(mapOf("error" to messages.get("embed.error.forbidden")))

    private fun fail(result: Outcome.Fail): ResponseEntity<Map<String, Any>> {
        val error = messages.get(result.error)
        val body = if (result.deleted) mapOf("error" to error, "deleted" to true) else mapOf("error" to error)
        return ResponseEntity.status(result.status).body(body)
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class UpdateSentRequest(val payloadJson: String? = null, val title: String? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class PreviewLinkRequest(val link: String = "")

    // IDs als String — Discord-IDs überschreiten Number.MAX_SAFE_INTEGER
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ImportRequest(val channelId: String = "0", val messageIds: List<String> = emptyList())
}
