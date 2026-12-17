package de.topicelite.admin_panel.driver.controllers

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseBody

@Controller
@RequestMapping("/admin/embed")
class EmbedAdminController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val embedBuilderService: EmbedBuilderService,
    private val embedChannelPermissionService: EmbedChannelPermissionService,
    private val webUserService: WebUserService,
) {

    @GetMapping
    fun adminPage(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedPermissions && !webUser.administrator) {
            return NO_PERMISSION
        }
        model.addAttribute("webUser", webUser)
        model.addAttribute("permissions", embedChannelPermissionService.getAllPermissions())
        model.addAttribute("templates", embedBuilderService.getAllTemplates())
        model.addAttribute("guildChannels", embedBuilderService.getGuildTextChannels())
        model.addAttribute("webUsers", webUserService.getAllActive())
        return "admin/embed"
    }

    @GetMapping("/api/channels")
    @ResponseBody
    fun getAllGuildChannels(authentication: Authentication): ResponseEntity<List<EmbedBuilderService.GuildChannelDto>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedPermissions && !webUser.administrator) {
            return ResponseEntity.status(403).build()
        }
        return ResponseEntity.ok(embedBuilderService.getGuildTextChannels())
    }

    @PostMapping("/api/permissions")
    @ResponseBody
    fun addPermission(
        authentication: Authentication,
        @RequestBody body: AddPermissionRequest,
    ): ResponseEntity<Map<String, Any>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedPermissions && !webUser.administrator) {
            return ResponseEntity.status(403).build()
        }
        val targetUser = runCatching { webUserService.getById(body.webUserId) }.getOrNull()
            ?: return ResponseEntity.badRequest().build()
        // Only an admin grants their own channel permissions (like /webuser/{id}/edit/embed-channels).
        if (!webUser.administrator && targetUser.id == webUser.id) return ResponseEntity.status(403).build()
        val channelId = body.channelId.toLongOrNull() ?: return ResponseEntity.badRequest().build()
        val perm = embedChannelPermissionService.addPermission(targetUser, channelId, body.channelName)
        return ResponseEntity.ok(mapOf("id" to perm.id!!, "channelName" to perm.channelName))
    }

    @DeleteMapping("/api/permissions/{id}")
    @ResponseBody
    fun removePermission(
        authentication: Authentication,
        @PathVariable id: Long,
    ): ResponseEntity<Void> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageEmbedPermissions && !webUser.administrator) {
            return ResponseEntity.status(403).build()
        }
        embedChannelPermissionService.removePermission(id)
        return ResponseEntity.ok().build()
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class AddPermissionRequest(
        val webUserId: Long = 0L,
        val channelId: String = "0",
        val channelName: String = "",
    )
}
