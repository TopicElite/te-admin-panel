package de.topicelite.admin_panel.driver.controllers

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.discord.services.SentEmbedService
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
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

@Controller
@RequestMapping("/embed")
class EmbedBuilderController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val embedBuilderService: EmbedBuilderService,
    private val embedChannelPermissionService: EmbedChannelPermissionService,
    private val sentEmbedService: SentEmbedService,
    private val messages: PanelMessages,
) {
    private val mapper = jacksonObjectMapper()

    /**
     * Builder-Zugang — dieselben Rechte wie die Seite `/embed` und `SentEmbedController.hasPageAccess`.
     * canManageDeployRequests: Discord-Changelogs über „Gesendete Embeds" bearbeiten.
     * Gilt auch für Senden und Vorlagen-Abruf: eine Kanal-Freigabe allein (bleibt beim Entzug des
     * Builder-Rechts stehen) reicht nicht, um per fetch an der Seite vorbei als Bot zu posten.
     */
    private fun hasBuilderAccess(webUser: WebUser): Boolean =
        webUser.administrator
            || webUser.permissions.canUseEmbedBuilder
            || webUser.permissions.canManageEmbedPermissions
            || webUser.permissions.canManageDeployRequests

    @GetMapping
    fun builderPage(
        authentication: Authentication,
        model: Model,
        @RequestParam(required = false) tplId: Long?,
        @RequestParam(required = false) sentId: Long?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasBuilderAccess(webUser)) {
            return NO_PERMISSION
        }
        model.addAttribute("webUser", webUser)
        if (sentId != null) {
            // Bearbeiten-Modus: live aus Discord gelesen, Fallback auf den gespeicherten Stand.
            // Steht der Kanal nicht in allowedChannels (z. B. Changelog-Kanal für
            // canManageDeployRequests), legt das Builder-JS ihn als gesperrte Option an —
            // so bietet die Senden-Auswahl keinen Kanal ohne Sende-Freigabe an.
            val sent = sentEmbedService.loadForEditor(sentId, webUser) ?: return "redirect:/embed/sent?NotFound"
            model.addAttribute("preloadSentJson", mapper.writeValueAsString(sent))
        }
        model.addAttribute("allowedChannels", embedBuilderService.getAllowedChannels(webUser))
        if (tplId != null) {
            val tpl = embedBuilderService.getTemplateById(tplId)
            if (tpl != null) {
                val dto = TemplateDto(tpl.id!!, tpl.name, tpl.channelId, tpl.channelName, tpl.accentColor, tpl.componentsJson, tpl.discordCommandEnabled)
                model.addAttribute("preloadTemplateJson", mapper.writeValueAsString(dto))
            }
        }
        return "embed/builder"
    }

    @GetMapping("/api/channels")
    @ResponseBody
    fun getAllowedChannels(authentication: Authentication): ResponseEntity<List<EmbedBuilderService.GuildChannelDto>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasBuilderAccess(webUser)) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(embedBuilderService.getAllowedChannels(webUser))
    }

    @GetMapping("/api/all-channels")
    @ResponseBody
    fun getAllGuildChannels(authentication: Authentication): ResponseEntity<List<EmbedBuilderService.GuildChannelDto>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val hasAccess = webUser.administrator || webUser.permissions.canUseEmbedBuilder || webUser.permissions.canManageEmbedPermissions
        if (!hasAccess) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(embedBuilderService.getAllTextChannels())
    }

    @GetMapping("/api/guild-roles")
    @ResponseBody
    fun getGuildRoles(authentication: Authentication): ResponseEntity<List<EmbedBuilderService.GuildRoleDto>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val hasAccess = webUser.administrator || webUser.permissions.canUseEmbedBuilder || webUser.permissions.canManageEmbedPermissions
        if (!hasAccess) return ResponseEntity.status(403).build()
        return ResponseEntity.ok(embedBuilderService.getGuildRoles())
    }

    @GetMapping("/api/templates")
    @ResponseBody
    fun getTemplates(
        authentication: Authentication,
        @RequestParam channelId: Long,
    ): ResponseEntity<List<TemplateDto>> {
        // Vorlagen sind interne Entwürfe (unveröffentlichte Ankündigungen) — nur mit Builder-Zugang
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!hasBuilderAccess(webUser)) return ResponseEntity.status(403).build()
        val templates = embedBuilderService.getTemplatesForChannel(channelId)
        val dtos = templates.map { t ->
            TemplateDto(t.id!!, t.name, t.channelId, t.channelName, t.accentColor, t.componentsJson, t.discordCommandEnabled)
        }
        return ResponseEntity.ok(dtos)
    }

    @PostMapping("/api/send")
    @ResponseBody
    fun sendEmbed(
        authentication: Authentication,
        @RequestBody body: SendEmbedRequest,
    ): ResponseEntity<Map<String, String>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        // Erst Builder-Zugang, dann (im Service) die Kanal-Freigabe — wie SentEmbedController
        if (!hasBuilderAccess(webUser)) {
            return ResponseEntity.status(403).body(mapOf("error" to messages.get("embed.error.forbidden")))
        }
        val channelId = body.channelId.toLongOrNull()
            ?: return ResponseEntity.badRequest().body(mapOf("error" to messages.get("embed.error.invalid-channel")))
        return when (val result = embedBuilderService.sendEmbed(channelId, body.payloadJson, webUser)) {
            is EmbedBuilderService.SendResult.Rejected ->
                ResponseEntity.status(result.status).body(mapOf("error" to messages.get(result.error)))
            is EmbedBuilderService.SendResult.Sent -> {
                val sent = sentEmbedService.record(
                    message = result.message,
                    channel = result.channel,
                    payload = result.payload,
                    source = SentEmbedSource.BUILDER,
                    createdBy = webUser,
                    title = body.title,
                    templateId = body.templateId,
                )
                ResponseEntity.ok(mapOf(
                    "status" to "ok",
                    "sentEmbedId" to sent.id.toString(),
                    "messageUrl" to result.message.jumpUrl,
                ))
            }
        }
    }

    @PostMapping("/api/templates")
    @ResponseBody
    fun saveTemplate(
        authentication: Authentication,
        @RequestBody body: SaveTemplateRequest,
    ): ResponseEntity<TemplateDto> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedTemplates && !webUser.administrator) {
            return ResponseEntity.status(403).build()
        }
        val saved = embedBuilderService.saveTemplate(
            id = null,
            name = body.name,
            channelId = body.channelId?.toLongOrNull(),
            channelName = body.channelName,
            accentColor = body.accentColor,
            componentsJson = body.componentsJson,
            discordCommandEnabled = body.discordCommandEnabled,
            createdBy = webUser,
        )
        return ResponseEntity.ok(TemplateDto(saved.id!!, saved.name, saved.channelId, saved.channelName, saved.accentColor, saved.componentsJson, saved.discordCommandEnabled))
    }

    @PutMapping("/api/templates/{id}")
    @ResponseBody
    fun updateTemplate(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestBody body: SaveTemplateRequest,
    ): ResponseEntity<TemplateDto> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedTemplates && !webUser.administrator) {
            return ResponseEntity.status(403).build()
        }
        val saved = embedBuilderService.saveTemplate(
            id = id,
            name = body.name,
            channelId = body.channelId?.toLongOrNull(),
            channelName = body.channelName,
            accentColor = body.accentColor,
            componentsJson = body.componentsJson,
            discordCommandEnabled = body.discordCommandEnabled,
            createdBy = webUser,
        )
        return ResponseEntity.ok(TemplateDto(saved.id!!, saved.name, saved.channelId, saved.channelName, saved.accentColor, saved.componentsJson, saved.discordCommandEnabled))
    }

    @DeleteMapping("/api/templates/{id}")
    @ResponseBody
    fun deleteTemplate(
        authentication: Authentication,
        @PathVariable id: Long,
    ): ResponseEntity<Void> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedTemplates && !webUser.administrator) {
            return ResponseEntity.status(403).build()
        }
        embedBuilderService.deleteTemplate(id)
        return ResponseEntity.ok().build()
    }

    data class TemplateDto(
        val id: Long,
        val name: String,
        val channelId: Long?,
        val channelName: String?,
        val accentColor: String,
        val componentsJson: String,
        val discordCommandEnabled: Boolean = false,
    )

    // channelId als String statt Long — Discord-IDs überschreiten Number.MAX_SAFE_INTEGER in JavaScript,
    // parseInt() verliert Präzision. String → toLong() auf Server-Seite ist verlustfrei.
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class SendEmbedRequest(
        val channelId: String = "0",
        val payloadJson: String = "{}",
        /** Optionaler Anzeigename in „Gesendete Embeds" — leer = erste Textzeile. */
        val title: String? = null,
        /** Vorlage, aus der gesendet wurde (reine Info für SentEmbed). */
        val templateId: Long? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class SaveTemplateRequest(
        val name: String = "",
        val channelId: String? = null,
        val channelName: String? = null,
        val accentColor: String = "#5865F2",
        val componentsJson: String = "[]",
        val discordCommandEnabled: Boolean = false,
    )
}
