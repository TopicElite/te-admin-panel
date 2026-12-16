package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.entities.ApiToken
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.services.apitoken.ApiTokenException
import de.topicelite.admin_panel.services.apitoken.ApiTokenGuide
import de.topicelite.admin_panel.services.apitoken.ApiTokenIpAllowList
import de.topicelite.admin_panel.services.apitoken.ApiTokenService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.utils.ClientAddress
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Persönliche API-Tokens im Browser: `/profile/api-tokens` (eigene, Recht `canUseApiTokens`) und
 * `/admin/api-tokens` (alle, nur Administratoren). Die API selbst liegt unter `api/v1/`.
 *
 * Erstellen antwortet per JSON (`tePost`), damit der Klartext **nie** in einer Weiterleitung landet:
 * Flash-Attribute lägen bis zum nächsten Aufruf in der JDBC-Session, also in der Datenbank.
 */
@Controller
class ApiTokenController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val apiTokenService: ApiTokenService,
    private val mainConfig: MainConfig,
    private val moduleService: ModuleService,
    private val branding: Branding,
    private val messages: PanelMessages,
) {

    /** Scopes the user may choose: own rights, and the module of the scope is on (docs/modules.md). */
    private fun selectableScopes(webUser: WebUser): List<ApiTokenScope> = ApiTokenScope.entries.filter {
        it.allowedFor(webUser.permissions, webUser.administrator) && moduleService.isScopeAvailable(it)
    }

    /**
     * [editable] = Besitzer darf Scopes/IP ändern (nicht widerrufen, nicht abgelaufen, Recht vorhanden).
     * [notAllowed] = gespeicherte Scopes, deren Recht der Besitzer gerade nicht hat — fallen beim Speichern weg;
     * [notAllowedNames] = ihre Namen in der Sprache der Anfrage, kommagetrennt (Hinweis im Bearbeiten-Dialog).
     */
    data class TokenRow(
        val token: ApiToken,
        val state: ApiTokenService.TokenState,
        val editable: Boolean = false,
        val notAllowed: List<ApiTokenScope> = emptyList(),
        val notAllowedNames: String = "",
    ) {
        /** Enum-Namen der gespeicherten Scopes, kommagetrennt — für das Bearbeiten-Formular. */
        val scopeNames: String get() = token.scopes.joinToString(",") { it.name }
    }

    @GetMapping("/profile/api-tokens")
    fun ownTokens(
        authentication: Authentication, @RequestParam(required = false) usage: Long?, model: Model, request: HttpServletRequest,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val ownerId = webUser.id ?: return NO_PERMISSION
        val tokens = apiTokenService.listOwn(ownerId)
        // Ohne Recht nur ansehen und widerrufen (Tokens ruhen dann ohnehin), nicht neu erstellen
        if (!webUser.permissions.canUseApiTokens && tokens.isEmpty()) return NO_PERMISSION
        val now = utcNow()
        model.addAttribute("webUser", webUser)
        // getWebUser liefert schon die effektiven Rechte; wählbar ist nur, was der Nutzer selbst darf
        val allowed = selectableScopes(webUser)
        val canCreate = webUser.permissions.canUseApiTokens
        model.addAttribute("rows", tokens.map { token ->
            val state = apiTokenService.stateOf(token, now)
            val notAllowed = ApiTokenScope.entries.filter { it in token.scopes && it !in allowed && moduleService.isScopeAvailable(it) }
            TokenRow(
                token, state,
                editable = canCreate && state != ApiTokenService.TokenState.REVOKED && state != ApiTokenService.TokenState.EXPIRED,
                notAllowed = notAllowed,
                notAllowedNames = notAllowed.joinToString(", ") { scope -> messages.get(UiMessage(scope.labelKey)) },
            )
        })
        model.addAttribute("canCreate", canCreate)
        model.addAttribute("scopes", allowed)
        model.addAttribute("scopeGroups", allowed.groupBy { it.group })
        model.addAttribute("clientIp", ClientAddress.of(request))
        model.addAttribute("maxIps", ApiTokenIpAllowList.MAX_ENTRIES)
        model.addAttribute("validityDays", ApiTokenService.VALIDITY_DAYS)
        model.addAttribute("defaultValidity", ApiTokenService.DEFAULT_VALIDITY_DAYS)
        model.addAttribute("maxActive", ApiTokenService.MAX_ACTIVE_PER_USER)
        model.addAttribute("apiBase", mainConfig.domain.ifBlank { "" } + "/api/v1")
        usage?.let { id -> tokens.firstOrNull { it.id == id } }?.let { addUsage(model, it) }
        return "profile/api-tokens"
    }

    /** Letzte Aufrufe und Änderungen eines Tokens (`?usage=<id>`). */
    private fun addUsage(model: Model, token: ApiToken) {
        model.addAttribute("usageToken", token)
        model.addAttribute("usage", apiTokenService.recentUsage(token.id!!))
        model.addAttribute("changes", apiTokenService.recentChanges(token.id!!))
    }

    /** Anleitung für KI-Werkzeuge als Markdown-Datei, mit den Scopes, die der Nutzer gerade wählen darf. Ohne Token. */
    @GetMapping("/profile/api-tokens/guide.md")
    fun guide(authentication: Authentication): ResponseEntity<String> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val ownerId = webUser.id ?: return ResponseEntity.status(403).build()
        if (!webUser.permissions.canUseApiTokens && apiTokenService.listOwn(ownerId).isEmpty()) {
            return ResponseEntity.status(403).build()
        }
        val allowed = selectableScopes(webUser).toSet()
        val markdown = ApiTokenGuide.render(
            ApiTokenGuide.template(), branding.panelName, mainConfig.domain, webUser.user.username, allowed, utcNow(),
        ) { messages.get(it, ApiTokenGuide.LOCALE) }
        return ResponseEntity.ok()
            .contentType(MediaType("text", "markdown", Charsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"${ApiTokenGuide.FILE_NAME}\"")
            .body(markdown)
    }

    @PostMapping("/profile/api-tokens")
    @ResponseBody
    fun create(
        authentication: Authentication,
        @RequestParam name: String,
        @RequestParam(required = false) scopes: List<String>?,
        @RequestParam(defaultValue = "30") validityDays: Int,
        @RequestParam(required = false) allowedIps: String?,
    ): ResponseEntity<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val parsed = parseScopes(scopes.orEmpty())
        if (parsed.any { !moduleService.isScopeAvailable(it) }) return rejected(messages.get("api-token.error.module-off"))
        return try {
            val created = apiTokenService.create(webUser, name, parsed, validityDays, allowedIps)
            ResponseEntity.ok(
                mapOf(
                    "success" to true,
                    "token" to created.plaintext,
                    "name" to created.token.name,
                    "expiresAt" to created.token.expiresAt.toString(),
                )
            )
        } catch (e: ApiTokenException) {
            rejected(messages.get(e.userMessage))
        }
    }

    private fun parseScopes(raw: List<String>): Set<ApiTokenScope> =
        raw.mapNotNull { name -> ApiTokenScope.entries.firstOrNull { it.name == name } }.toSet()

    /** Abgelehnt als 422 statt 5xx — Cloudflare ersetzte sonst die Meldung. */
    private fun rejected(error: String): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.unprocessableContent().body(mapOf("success" to false, "error" to error))

    /**
     * Scopes und IP-Bindung eines eigenen Tokens ändern. Antwortet per JSON (`tePost`) und gibt den Token
     * **nicht** zurück — er bleibt derselbe, das Panel kennt ihn gar nicht mehr. Fremde Tokens → „nicht gefunden“.
     */
    @PostMapping("/profile/api-tokens/{id}/edit")
    @ResponseBody
    fun edit(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam(required = false) scopes: List<String>?,
        @RequestParam(required = false) allowedIps: String?,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val raw = scopes.orEmpty()
        val parsed = parseScopes(raw)
        if (parsed.size != raw.distinct().size) return rejected(messages.get("api-token.error.unknown-scope"))
        if (parsed.any { !moduleService.isScopeAvailable(it) }) return rejected(messages.get("api-token.error.module-off"))
        // Scopes abgeschalteter Module stehen nicht im Formular: gespeicherte bleiben erhalten
        val kept = webUser.id?.let { ownerId -> apiTokenService.listOwn(ownerId).firstOrNull { it.id == id } }
            ?.scopes.orEmpty().filterNot { moduleService.isScopeAvailable(it) }
            .filter { it.allowedFor(webUser.permissions, webUser.administrator) }
        return try {
            val changed = apiTokenService.update(id, webUser, parsed + kept, allowedIps, ClientAddress.of(request))
            ResponseEntity.ok(mapOf("success" to true, "changed" to changed))
        } catch (e: ApiTokenException) {
            rejected(messages.get(e.userMessage))
        }
    }

    @PostMapping("/profile/api-tokens/{id}/revoke")
    fun revokeOwn(authentication: Authentication, @PathVariable id: Long, redirectAttributes: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        revoke(id, webUser, null, ownOnly = true, redirectAttributes)
        return "redirect:/profile/api-tokens"
    }

    @GetMapping("/admin/api-tokens")
    fun adminTokens(authentication: Authentication, @RequestParam(required = false) usage: Long?,
                    @RequestParam(defaultValue = "false") all: Boolean, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        val now = utcNow()
        val rows = apiTokenService.listAll().map { TokenRow(it, apiTokenService.stateOf(it, now)) }
            .filter { all || it.state == ApiTokenService.TokenState.ACTIVE || it.state == ApiTokenService.TokenState.DORMANT }
        model.addAttribute("webUser", webUser)
        model.addAttribute("rows", rows)
        model.addAttribute("showAll", all)
        usage?.let { apiTokenService.findById(it) }?.let { addUsage(model, it) }
        return "admin/api-tokens"
    }

    @PostMapping("/admin/api-tokens/{id}/revoke")
    fun revokeAdmin(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam(required = false) reason: String?,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return NO_PERMISSION
        revoke(id, webUser, reason, ownOnly = false, redirectAttributes)
        return "redirect:/admin/api-tokens"
    }

    private fun revoke(
        id: Long, webUser: WebUser, reason: String?, ownOnly: Boolean,
        redirectAttributes: RedirectAttributes,
    ) {
        val token = apiTokenService.findById(id)
        if (token == null || (ownOnly && token.owner.id != webUser.id)) {
            redirectAttributes.addFlashAttribute("error", messages.get("api-token.error.not-found"))
            return
        }
        try {
            apiTokenService.revoke(id, webUser, reason)
            redirectAttributes.addFlashAttribute("success", messages.get("api-token.revoked", token.name))
        } catch (e: ApiTokenException) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.userMessage))
        }
    }
}
