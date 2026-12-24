package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.PathPlaceholders
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.DetectedIntegrations
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnectionCheck
import de.topicelite.admin_panel.gameserver.GameServerForm
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerSaveResult
import de.topicelite.admin_panel.gameserver.GameServerSecret
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ResourceUpdates
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.serverKey
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.ssh.HostKey
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.fivem.BridgeRefusals
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/** `/settings/servers`: the servers the panel works with. Administrators only. Docs: `docs/servers.md`. */
@Controller
@RequestMapping("/settings/servers")
class GameServerController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val servers: GameServerService,
    private val connectionCheck: GameServerConnectionCheck,
    private val ssh: SshClient,
    private val settingsTabs: SettingsTabs,
    private val roles: GameServerRoles,
    private val messages: PanelMessages,
    private val refusals: BridgeRefusals,
) {
    /** What the page shows about stored secrets: only whether they are set. [labelKey] = message with its name. */
    data class SecretRow(val name: String, val labelKey: String, val stored: Boolean)

    /**
     * A result of "Test connection", translated for the page (flash attribute `checks`, also shown in the guide).
     * [skipped] = the check could not run, shown as "not checked" instead of "error".
     */
    data class CheckResult(val label: String, val success: Boolean, val message: String, val skipped: Boolean = false) : java.io.Serializable

    /** [effective] = who does it now, assigned or automatically. */
    data class RoleRow(val role: ServerRole, val assigned: GameServer?, val effective: GameServer?)

    @GetMapping
    fun list(model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        page(model, webUser)
        model.addAttribute("servers", servers.all())
        model.addAttribute("roles", ServerRole.entries.map { RoleRow(it, roles.assigned(it), roles.server(it)) })
        return "settings/servers"
    }

    @PostMapping("/roles")
    fun assignRole(
        @RequestParam role: ServerRole,
        @RequestParam(defaultValue = "") server: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        if (server.isBlank()) {
            roles.assign(role, null, webUser.auditActor)
        } else {
            ServerKey.parse(server)?.let { roles.assign(role, it, webUser.auditActor) }
        }
        redirectAttributes.addFlashAttribute("success", messages.get("server.role.saved", UiMessage(role.labelKey)))
        return LIST
    }

    @GetMapping("/new")
    fun new(model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        // The first server is the main server unless the user says otherwise
        return form(model, webUser, null, GameServerForm(primaryServer = servers.primary() == null))
    }

    @PostMapping("/new")
    fun create(
        @ModelAttribute("form") form: GameServerForm,
        model: Model,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        return when (val result = servers.create(form, webUser.auditActor)) {
            is GameServerSaveResult.Rejected -> form(model, webUser, null, form, result.problems)
            is GameServerSaveResult.Saved -> saved(result, redirectAttributes)
        }
    }

    @GetMapping("/{key}")
    fun edit(@PathVariable key: String, model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        return form(model, webUser, server, GameServerForm.of(server))
    }

    @PostMapping("/{key}")
    fun update(
        @PathVariable key: String,
        @ModelAttribute("form") form: GameServerForm,
        model: Model,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val serverKey = ServerKey.parse(key) ?: return LIST
        return when (val result = servers.update(serverKey, form, webUser.auditActor)) {
            null -> LIST
            is GameServerSaveResult.Rejected -> form(model, webUser, servers.find(serverKey), form, result.problems)
            is GameServerSaveResult.Saved -> saved(result, redirectAttributes)
        }
    }

    @PostMapping("/{key}/clear-secret")
    fun clearSecret(
        @PathVariable key: String,
        @RequestParam secret: GameServerSecret,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        ServerKey.parse(key)?.let { servers.clearSecret(it, secret, webUser.auditActor) }
        redirectAttributes.addFlashAttribute("success", messages.get("settings.secret.cleared", UiMessage(secret.labelKey)))
        return detail(key)
    }

    @PostMapping("/{key}/test")
    fun test(@PathVariable key: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        redirectAttributes.addFlashAttribute("checks", connectionCheck.run(server).map { CheckResult(messages.get(it.label), it.success, messages.get(it.message), it.skipped) })
        return detail(server.key)
    }

    /**
     * "Generate key": a new bridge key, shown once on the page this request renders. Rendered directly, not
     * through a redirect: a flash attribute would put the key into the session table.
     */
    @PostMapping("/{key}/bridge-key/generate")
    fun generateBridgeKey(@PathVariable key: String, model: Model, authentication: Authentication): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val serverKey = ServerKey.parse(key) ?: return LIST
        val generated = servers.generateBridgeKey(serverKey, webUser.auditActor) ?: return LIST
        val server = servers.find(serverKey) ?: return LIST
        model.addAttribute("generatedBridgeKey", generated)
        model.addAttribute("success", messages.get("server.bridge-key.generated"))
        return form(model, webUser, server, GameServerForm.of(server))
    }

    /** "Allow this sender": only the address the panel last refused for this server (`BridgeRefusals`). */
    @PostMapping("/{key}/bridge/allow-sender")
    fun allowBridgeSender(
        @PathVariable key: String,
        @RequestParam address: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val serverKey = ServerKey.parse(key) ?: return LIST
        val refused = refusals.openOriginRefusal(serverKey.value)?.address
        if (servers.allowBridgeSource(serverKey, address.trim(), refused, webUser.auditActor)) {
            redirectAttributes.addFlashAttribute("success", messages.get("server.bridge-refusal.allowed", address.trim()))
        } else {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("server.bridge-refusal.stale")))
        }
        return detail(key)
    }

    /** Own form, not part of the server form: unchecked boxes must mean "off" without touching other fields. */
    @PostMapping("/{key}/multi-server")
    fun updateMultiServer(
        @PathVariable key: String,
        @RequestParam(defaultValue = "false") enforceBans: Boolean,
        @RequestParam(defaultValue = "false") recordTeamActions: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val serverKey = ServerKey.parse(key) ?: return LIST
        if (!servers.updateMultiServer(serverKey, enforceBans, recordTeamActions, webUser.auditActor)) return LIST
        redirectAttributes.addFlashAttribute("success", messages.get("server.multi.saved"))
        return detail(key)
    }

    /** Asks the server for its host keys. Nothing is trusted until a person confirms them. */
    @PostMapping("/{key}/host-key/scan")
    fun scanHostKey(@PathVariable key: String, authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        val host = server.sshHost ?: return detail(server.key)
        try {
            val keys = ssh.scanHostKeys(host, server.sshPort)
            redirectAttributes.addFlashAttribute("scannedKeys", keys)
            redirectAttributes.addFlashAttribute("scannedKeysText", HostKey.format(keys))
        } catch (e: FileAccessException) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get(e.userMessage)))
        }
        return detail(server.key)
    }

    @PostMapping("/{key}/host-key/confirm")
    fun confirmHostKey(
        @PathVariable key: String,
        @RequestParam hostKeys: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val keys = runCatching { HostKey.parseStored(hostKeys) }.getOrDefault(emptyList())
        if (keys.isEmpty()) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("server.host-key.invalid")))
        } else {
            ServerKey.parse(key)?.let { servers.confirmHostKeys(it, keys, webUser.auditActor) }
            redirectAttributes.addFlashAttribute("success", messages.get("server.host-key.confirmed"))
        }
        return detail(key)
    }

    @PostMapping("/{key}/delete")
    fun delete(
        @PathVariable key: String,
        @RequestParam(defaultValue = "") confirmName: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = administrator(authentication) ?: return NO_PERMISSION
        val server = servers.find(ServerKey.parse(key)) ?: return LIST
        if (!ConfirmName.matches(confirmName, server.name)) {
            redirectAttributes.addFlashAttribute("errors", listOf(messages.get("server.delete.mismatch", server.name)))
            return detail(server.key)
        }
        servers.delete(server.serverKey, webUser.auditActor)
        redirectAttributes.addFlashAttribute("success", messages.get("server.deleted", server.name))
        return LIST
    }

    private fun form(
        model: Model,
        webUser: WebUser,
        server: GameServer?,
        form: GameServerForm,
        problems: List<UiMessage> = emptyList(),
    ): String {
        page(model, webUser)
        model.addAttribute("server", server)
        model.addAttribute("form", form)
        model.addAttribute("kinds", GameServerKind.entries)
        model.addAttribute("fileAccessTypes", FileAccessType.entries)
        model.addAttribute("placeholders", PathPlaceholders.current())
        model.addAttribute("secrets", GameServerSecret.entries.associate { it.name to SecretRow(it.name, it.labelKey, server != null && it.isSet(server)) })
        model.addAttribute("hostKeys", HostKey.parseStored(server?.sshHostKeys))
        model.addAttribute("integrations", DetectedIntegrations.read(server?.integrations))
        model.addAttribute("incompatibleResources", RunningResources.read(server?.resources).orEmpty().filter { it.compatible == false && it.bridgeMin != null })
        model.addAttribute("resourceUpdates", ResourceUpdates.read(server?.resourceUpdates))
        model.addAttribute("bridgeRefusal", server?.let { refusals.lastRefusal(it.key) })
        model.addAttribute("bridgeAllowable", server?.let { refusals.openOriginRefusal(it.key) })
        model.addAttribute("bridgeAdmitted", server?.let { refusals.lastAdmitted(it.key) })
        model.addAttribute("bridgeUnknownKey", refusals.lastUnknownKey())
        // Ticking "main server" here moves it away from this one: the page asks first (server-primary.js)
        val otherPrimary = servers.primary()?.takeIf { it.id != server?.id }
        model.addAttribute("primaryConfirm", otherPrimary?.let {
            val thisName = server?.name ?: form.name.ifBlank { messages.get("server.primary.confirm.this") }
            messages.get("server.primary.confirm", it.name, thisName)
        })
        if (problems.isNotEmpty()) model.addAttribute("errors", problems.map { messages.get(it) })
        return "settings/server"
    }

    private fun saved(result: GameServerSaveResult.Saved, redirectAttributes: RedirectAttributes): String {
        redirectAttributes.addFlashAttribute("success", messages.get("server.saved", result.server.name))
        if (result.notes.isNotEmpty()) redirectAttributes.addFlashAttribute("errors", result.notes.map { messages.get(it) })
        return detail(result.server.key)
    }

    private fun page(model: Model, webUser: WebUser) {
        model.addAttribute("user", webUser)
        model.addAttribute("tabs", settingsTabs.all())
        model.addAttribute("activeTab", SettingsTabs.SERVERS)
    }

    private fun administrator(authentication: Authentication): WebUser? =
        discordOAuth2Service.getWebUser(authentication).takeIf { it.administrator }

    private val WebUser.auditActor: String get() = AuditActor.of(this)

    private fun detail(key: String) = "redirect:/settings/servers/$key"

    private companion object {
        const val LIST = "redirect:/settings/servers"
    }
}
