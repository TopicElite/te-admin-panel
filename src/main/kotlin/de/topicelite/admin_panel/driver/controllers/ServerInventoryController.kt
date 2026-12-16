package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.ItemFilePaths
import de.topicelite.admin_panel.inventory.ResourceFolders
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionChoice
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionDetection
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettingsException
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/**
 * `/settings/servers/{key}/inventory`: the paths of the generated files on one server ([ItemFilePaths]), the item
 * extensions (on/off, path of the own file, suggested from what te_bridge reports) and „Raw-Lua mit Code erlauben“.
 * Owners and administrators only, every change in the audit log. Docs: `docs/items.md` → "File paths", "Extensions"
 */
@Controller
@RequestMapping("/settings/servers/{key}/inventory")
class ServerInventoryController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val servers: GameServerService,
    private val settings: ItemExtensionSettings,
    private val filePaths: ItemFilePaths,
    private val detection: ItemExtensionDetection,
    private val settingsTabs: SettingsTabs,
    private val messages: PanelMessages,
) {
    data class Row(
        val key: String,
        val labelKey: String,
        val hintKey: String,
        val resource: String,
        val checked: Boolean,
        val saved: Boolean,
        val path: String?,
        val defaultPath: String?,
        /** started, stopped, missing …; `null` = unknown. */
        val resourceState: String?,
        /** On, but the resource does not run: a warning, not an error. */
        val warning: Boolean,
    )

    @GetMapping
    fun page(@PathVariable key: String, model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        val report = detection.read(server)
        val suggested = detection.suggestion(report)
        val rows = settings.states(server).map { state ->
            val ext = state.extension
            val checked = if (state.saved) state.enabled else ext.key in suggested
            val resourceState = report?.state(ext.resource)
            Row(
                key = ext.key, labelKey = ext.labelKey, hintKey = ext.hintKey, resource = ext.resource,
                checked = checked, saved = state.saved, path = state.path, defaultPath = ext.defaultPath,
                resourceState = resourceState,
                warning = state.enabled && report != null && !report.running(ext.resource),
            )
        }
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingsTabs.SERVERS)
        model.addAttribute("server", server)
        model.addAttribute("rows", rows)
        model.addAttribute("anySaved", rows.any { it.saved })
        model.addAttribute("detection", report)
        model.addAttribute("codeAllowed", settings.codeAllowed(server))
        model.addAttribute("files", filePaths.states(server))
        model.addAttribute("fileOff", ItemFilePaths.OFF)
        // where ox_inventory lies according to te_bridge; no warning on a server without ox_inventory
        model.addAttribute("oxFolder", ResourceFolders.safeFolder(report?.paths?.get(InventoryFile.OX_INVENTORY)))
        model.addAttribute("oxMissing", report?.state(InventoryFile.OX_INVENTORY) == "missing")
        return "settings/server-inventory"
    }

    @PostMapping("/extensions")
    fun saveExtensions(
        @PathVariable key: String,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, "server.inventory.saved") { server, actor ->
        val choices = settings.states(server).associate { state ->
            val k = state.extension.key
            k to ItemExtensionChoice(enabled = form["ext.$k"] == "on" || form["ext.$k"] == "true", path = form["path.$k"])
        }
        settings.save(server, choices, actor)
    }

    /** Paths of the generated files: blank = default, `-` = not written on this server. */
    @PostMapping("/files")
    fun saveFiles(
        @PathVariable key: String,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, "server.inventory.files.saved") { server, actor ->
        filePaths.save(server, InventoryFile.entries.associateWith { form["file.${it.key}"] }, actor)
    }

    @PostMapping("/detect")
    fun detect(@PathVariable key: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        val id = detection.request(server, webUser.auditActor)
        if (id == null) redirectAttributes.addFlashAttribute("errors", listOf(messages.get("server.inventory.detect.unavailable")))
        else redirectAttributes.addFlashAttribute("success", messages.get("server.inventory.detect.requested", id))
        return page(server)
    }

    /** Switching needs the confirmation box: the code runs on the game server and on every player's computer. */
    @PostMapping("/code")
    fun saveCode(
        @PathVariable key: String,
        @RequestParam(defaultValue = "false") allowed: Boolean,
        @RequestParam(defaultValue = "false") confirmed: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = act(key, authentication, redirectAttributes, if (allowed) "server.inventory.code.on" else "server.inventory.code.off") { server, actor ->
        if (allowed && !settings.codeAllowed(server) && !confirmed) throw ItemExtensionSettingsException("server.inventory.code.confirm-missing")
        settings.setCodeAllowed(server, allowed, actor)
    }

    private fun act(
        key: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
        successKey: String,
        change: (GameServer, String) -> Unit,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        try {
            change(server, webUser.auditActor)
            redirectAttributes.addFlashAttribute("success", messages.get(successKey))
        } catch (e: ItemExtensionSettingsException) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get(UiMessage(e.messageKey, *e.args))))
        }
        return page(server)
    }

    private fun administrator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    private val WebUser.auditActor: String get() = AuditActor.of(this)

    private fun page(server: GameServer) = "redirect:/settings/servers/${server.key}/inventory"

    private companion object {
        const val LIST = "redirect:/settings/servers"
    }
}
