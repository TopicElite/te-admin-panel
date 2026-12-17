package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.entities.ApiToken
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.entities.ApiTokenChange
import de.topicelite.admin_panel.repositories.ApiTokenChangeRepository
import de.topicelite.admin_panel.repositories.ApiTokenRepository
import de.topicelite.admin_panel.repositories.ApiTokenUsageRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.time.utcNow
import org.mockito.ArgumentMatchers.anyString
import org.springframework.mock.env.MockEnvironment
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Personal API tokens: format, hash, and above all the check per request. A token may never do more
 * than its owner; a block, team role or revoked right takes effect at once (`docs/api.md`).
 */
class ApiTokenServiceTest {

    private val tokenRepository = mock(ApiTokenRepository::class.java)
    private val usageRepository = mock(ApiTokenUsageRepository::class.java)
    private val webUserRepository = mock(WebUserRepository::class.java)
    private val changeRepository = mock(ApiTokenChangeRepository::class.java)
    private val service = ApiTokenService(tokenRepository, usageRepository, webUserRepository, changeRepository)

    private companion object {
        const val IP = "203.0.113.7"
    }

    private fun owner(
        canUseApiTokens: Boolean = true,
        canCreateDeployRequest: Boolean = true,
        active: Boolean = true,
        blocked: Boolean = false,
        administrator: Boolean = false,
        group: ToolPermissionGroup? = null,
    ) = WebUser(
        user = User().apply { username = "dev" },
        webUserActive = active,
        blocked = blocked,
        administratorGranted = administrator,
        permissions = WebUserPermissions(canUseApiTokens = canUseApiTokens, canCreateDeployRequest = canCreateDeployRequest),
        toolPermissionGroup = group,
        id = 7,
    )

    private fun storedToken(
        raw: String,
        owner: WebUser,
        expiresAt: LocalDateTime = utcNow().plusDays(1),
        revoked: Boolean = false,
    ): ApiToken {
        val token = ApiToken(
            owner = owner, name = "CI bot", tokenHash = ApiTokenService.hash(raw), displayPrefix = raw.take(12),
            scopes = mutableSetOf(ApiTokenScope.DEPLOY_CREATE, ApiTokenScope.DEPLOY_READ), expiresAt = expiresAt, id = 3,
        )
        token.allowedIps = IP
        if (revoked) token.revokedAt = utcNow().minusHours(1)
        `when`(tokenRepository.findByTokenHash(ApiTokenService.hash(raw))).thenReturn(token)
        return token
    }

    // ── Format and hash ──────────────────────────────────────────────────

    @Test
    fun `erzeugter Token hat Praefix und 40 Zeichen Base62`() {
        val raw = ApiTokenService.generateRaw()
        assertTrue(raw.startsWith("tep_"))
        assertEquals(44, raw.length)
        assertTrue(ApiTokenService.looksLikeToken(raw))
    }

    @Test
    fun `zwei Tokens sind verschieden`() {
        assertNotEquals(ApiTokenService.generateRaw(), ApiTokenService.generateRaw())
    }

    @Test
    fun `Hash ist SHA-256 hex und stabil`() {
        val hash = ApiTokenService.hash("tep_abc")
        assertEquals(64, hash.length)
        assertEquals(hash, ApiTokenService.hash("tep_abc"))
        assertNotEquals(hash, ApiTokenService.hash("tep_abd"))
    }

    @Test
    fun `falsches Format wird ohne DB-Zugriff abgewiesen`() {
        listOf(null, "", "tep_kurz", "ghp_" + "a".repeat(40), "tep_" + "a".repeat(39) + "!").forEach { raw ->
            val result = service.authenticate(raw, IP)
            assertIs<ApiTokenService.AuthResult.Denied>(result)
            assertEquals("INVALID_TOKEN", result.code)
        }
        verify(tokenRepository, never()).findByTokenHash(anyString())
    }

    // ── Check per request ────────────────────────────────────────────────

    @Test
    fun `gueltiger Token liefert Besitzer und wirksame Scopes`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner())
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Ok>(result)
        assertEquals(7L, result.principal.webUserId)
        assertEquals(setOf(ApiTokenScope.DEPLOY_CREATE, ApiTokenScope.DEPLOY_READ), result.principal.scopes)
    }

    @Test
    fun `unbekannter Token ist 401`() {
        val result = service.authenticate(ApiTokenService.generateRaw(), IP)
        assertIs<ApiTokenService.AuthResult.Denied>(result)
        assertEquals(401, result.status)
    }

    @Test
    fun `widerrufener Token ist 401 TOKEN_REVOKED`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner(), revoked = true)
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Denied>(result)
        assertEquals("TOKEN_REVOKED", result.code)
        assertEquals(3L, result.tokenId)
    }

    @Test
    fun `abgelaufener Token ist 401 TOKEN_EXPIRED`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner(), expiresAt = utcNow().minusMinutes(1))
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Denied>(result)
        assertEquals("TOKEN_EXPIRED", result.code)
    }

    @Test
    fun `gesperrter Besitzer ist 403`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner(blocked = true))
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Denied>(result)
        assertEquals("USER_INACTIVE", result.code)
    }

    @Test
    fun `Besitzer ohne Team-Rolle ist 403, auch als Administrator`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner(active = false))
        assertEquals("USER_INACTIVE", (service.authenticate(raw, IP) as ApiTokenService.AuthResult.Denied).code)

        // Stricter than the browser login: the admin flag is enough there, not for tokens
        val adminRaw = ApiTokenService.generateRaw()
        storedToken(adminRaw, owner(active = false, administrator = true))
        assertEquals("USER_INACTIVE", (service.authenticate(adminRaw, IP) as ApiTokenService.AuthResult.Denied).code)

        val activeAdminRaw = ApiTokenService.generateRaw()
        storedToken(activeAdminRaw, owner(administrator = true, canUseApiTokens = false, canCreateDeployRequest = false))
        assertIs<ApiTokenService.AuthResult.Ok>(service.authenticate(activeAdminRaw, IP))
    }

    @Test
    fun `Owner braucht keine Team-Rolle, nach dem Entfernen aus panel owners ruhen die Tokens`() {
        val env = MockEnvironment().withProperty(PanelOwners.PROPERTY, "4242")
        PanelOwners.install(PanelOwners(env))
        try {
            val raw = ApiTokenService.generateRaw()
            val token = storedToken(raw, owner(active = false, canUseApiTokens = false, canCreateDeployRequest = false)
                .also { it.user.discordIdLong = 4242 })
            assertIs<ApiTokenService.AuthResult.Ok>(service.authenticate(raw, IP))

            env.setProperty(PanelOwners.PROPERTY, "")
            assertEquals("USER_INACTIVE", (service.authenticate(raw, IP) as ApiTokenService.AuthResult.Denied).code)
            assertEquals(ApiTokenService.TokenState.DORMANT, service.stateOf(token))
        } finally {
            PanelOwners.install(null)
        }
    }

    @Test
    fun `Recht entzogen macht den Token sofort wirkungslos`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner(canUseApiTokens = false))
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Denied>(result)
        assertEquals("NO_API_PERMISSION", result.code)
    }

    @Test
    fun `ohne Deploy-Recht bleiben keine Deploy-Scopes`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner(canCreateDeployRequest = false))
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Ok>(result)
        assertTrue(result.principal.scopes.isEmpty())
    }

    @Test
    fun `Recht ueber die Tool-Gruppe zaehlt`() {
        val raw = ApiTokenService.generateRaw()
        val group = ToolPermissionGroup(canUseApiTokens = true, canCreateDeployRequest = true)
        storedToken(raw, owner(canUseApiTokens = false, canCreateDeployRequest = false, group = group))
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Ok>(result)
        assertEquals(2, result.principal.scopes.size)
    }

    // ── Create ───────────────────────────────────────────────────────────

    @Test
    fun `Erstellen speichert nur Hash und Praefix`() {
        val user = owner()
        `when`(webUserRepository.findById(7L)).thenReturn(java.util.Optional.of(user))
        `when`(tokenRepository.save(any(ApiToken::class.java))).thenAnswer { (it.arguments[0] as ApiToken).also { t -> t.id = 11 } }
        val created = service.create(user, " Build Server ", setOf(ApiTokenScope.DEPLOY_CREATE), 30, IP)
        assertTrue(ApiTokenService.looksLikeToken(created.plaintext))
        assertEquals(ApiTokenService.hash(created.plaintext), created.token.tokenHash)
        assertEquals(created.plaintext.take(12), created.token.displayPrefix)
        assertEquals("Build Server", created.token.name)
        assertTrue(created.token.expiresAt.isAfter(utcNow().plusDays(29)))
    }

    @Test
    fun `Erstellen ohne Recht scheitert`() {
        assertFailsWith<ApiTokenException> {
            service.create(owner(canUseApiTokens = false), "x", setOf(ApiTokenScope.DEPLOY_READ), 30)
        }
    }

    @Test
    fun `Scope ohne passendes Recht scheitert`() {
        assertFailsWith<ApiTokenException> {
            service.create(owner(canCreateDeployRequest = false), "x", setOf(ApiTokenScope.DEPLOY_CREATE), 30)
        }
    }

    @Test
    fun `nur 7, 30 oder 90 Tage`() {
        assertFailsWith<ApiTokenException> { service.create(owner(), "x", setOf(ApiTokenScope.DEPLOY_READ), 365) }
    }

    @Test
    fun `hoechstens fuenf aktive Tokens`() {
        // No any() matcher: it returns null, and Kotlin checks the non-null parameter LocalDateTime
        val repo = mock(ApiTokenRepository::class.java) { invocation ->
            if (invocation.method.name == "countActive") 5L else RETURNS_DEFAULTS.answer(invocation)
        }
        val limited = ApiTokenService(repo, usageRepository, webUserRepository, changeRepository)
        assertFailsWith<ApiTokenException> { limited.create(owner(), "x", setOf(ApiTokenScope.DEPLOY_READ), 30, IP) }
    }

    // ── IP binding and scopes with commands ─────────────────────────────

    private fun consoleOwner() = WebUser(
        user = User().apply { username = "dev" },
        webUserActive = true,
        permissions = WebUserPermissions(canUseApiTokens = true, canUseTxAdminConsoleTest = true),
        id = 8,
    )

    @Test
    fun `jeder Token braucht eine IP`() {
        listOf(ApiTokenScope.DEPLOY_READ, ApiTokenScope.TXADMIN_TEST_CONSOLE).forEach { scope ->
            val owner = if (scope.serverAction) consoleOwner() else owner()
            val e = assertFailsWith<ApiTokenException> { service.create(owner, "x", setOf(scope), 30) }
            assertEquals("api-token.error.ip-required", e.userMessage.key)
            assertTrue(TestMessages.german(e.userMessage).contains("IP"))
            assertFailsWith<ApiTokenException> { service.create(owner, "x", setOf(scope), 30, "  ") }
        }
    }

    @Test
    fun `Token ohne gespeicherte IP-Bindung gilt nirgends`() {
        val raw = ApiTokenService.generateRaw()
        val token = storedToken(raw, owner())
        listOf(null, "", "kaputt").forEach { stored ->
            token.allowedIps = stored
            val result = service.authenticate(raw, IP)
            assertIs<ApiTokenService.AuthResult.Denied>(result)
            assertEquals(403, result.status)
        }
        token.allowedIps = null
        assertEquals("IP_BINDING_MISSING", (service.authenticate(raw, IP) as ApiTokenService.AuthResult.Denied).code)
        assertEquals(ApiTokenService.TokenState.DORMANT, service.stateOf(token))
    }

    @Test
    fun `Scope mit Befehlen und IP wird gespeichert`() {
        val user = consoleOwner()
        `when`(webUserRepository.findById(8L)).thenReturn(java.util.Optional.of(user))
        `when`(tokenRepository.save(any(ApiToken::class.java))).thenAnswer { (it.arguments[0] as ApiToken).also { t -> t.id = 12 } }
        val created = service.create(user, "x", setOf(ApiTokenScope.TXADMIN_TEST_CONSOLE), 90, " 203.0.113.7 ")
        assertEquals("203.0.113.7", created.token.allowedIps)
    }

    @Test
    fun `fremde IP ist 403 IP_NOT_ALLOWED, eigene geht`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner()).allowedIps = "203.0.113.7,2a02:810::/48"
        assertEquals("IP_NOT_ALLOWED", (service.authenticate(raw, "198.51.100.1") as ApiTokenService.AuthResult.Denied).code)
        assertEquals("IP_NOT_ALLOWED", (service.authenticate(raw, null) as ApiTokenService.AuthResult.Denied).code)
        assertIs<ApiTokenService.AuthResult.Ok>(service.authenticate(raw, "203.0.113.7"))
        assertIs<ApiTokenService.AuthResult.Ok>(service.authenticate(raw, "2a02:810:0:1::5"))
    }

    @Test
    fun `Panel-Changelog nur fuer Administratoren`() {
        assertFailsWith<ApiTokenException> {
            service.create(owner(), "x", setOf(ApiTokenScope.PANEL_CHANGELOG), 30)
        }
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner()).scopes = mutableSetOf(ApiTokenScope.PANEL_CHANGELOG, ApiTokenScope.DEPLOY_READ)
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Ok>(result)
        assertEquals(setOf(ApiTokenScope.DEPLOY_READ), result.principal.scopes)
    }

    @Test
    fun `txAdmin-Scopes ohne txAdmin-Recht fallen weg`() {
        val raw = ApiTokenService.generateRaw()
        storedToken(raw, owner()).scopes = mutableSetOf(
            ApiTokenScope.TXADMIN_TEST_READ, ApiTokenScope.TXADMIN_TEST_CONSOLE, ApiTokenScope.TXADMIN_TEST_CONTROL,
            ApiTokenScope.CHANGELOG_ENTRIES, ApiTokenScope.DEPLOY_EDIT,
        )
        val result = service.authenticate(raw, IP)
        assertIs<ApiTokenService.AuthResult.Ok>(result)
        assertEquals(setOf(ApiTokenScope.DEPLOY_EDIT), result.principal.scopes)
    }

    // ── Edit (scopes and IP binding) ────────────────────────────────────

    private fun editable(raw: String = ApiTokenService.generateRaw(), owner: WebUser = owner()): ApiToken {
        val token = storedToken(raw, owner)
        `when`(tokenRepository.findById(3L)).thenReturn(java.util.Optional.of(token))
        return token
    }

    @Test
    fun `Bearbeiten aendert Scopes und IP, Hash bleibt, Protokoll alt und neu`() {
        val raw = ApiTokenService.generateRaw()
        val token = editable(raw)
        val hashBefore = token.tokenHash
        val changed = service.update(3L, owner(), setOf(ApiTokenScope.DEPLOY_EDIT), "198.51.100.4, 203.0.113.7", "10.0.0.1")
        assertTrue(changed)
        assertEquals(setOf(ApiTokenScope.DEPLOY_EDIT), token.scopes)
        assertEquals("198.51.100.4,203.0.113.7", token.allowedIps)
        assertEquals(hashBefore, token.tokenHash)
        val captor = org.mockito.ArgumentCaptor.forClass(ApiTokenChange::class.java)
        verify(changeRepository).save(captor.capture())
        assertEquals("deploy:create,deploy:read", captor.value.oldScopes)
        assertEquals("deploy:edit", captor.value.newScopes)
        assertEquals(IP, captor.value.oldIps)
        assertEquals("198.51.100.4,203.0.113.7", captor.value.newIps)
        // From the next request on: the new IP works, the new scopes apply
        val result = service.authenticate(raw, "198.51.100.4")
        assertIs<ApiTokenService.AuthResult.Ok>(result)
        assertEquals(setOf(ApiTokenScope.DEPLOY_EDIT), result.principal.scopes)
    }

    @Test
    fun `Bearbeiten ohne Aenderung schreibt kein Protokoll`() {
        editable()
        val changed = service.update(3L, owner(), setOf(ApiTokenScope.DEPLOY_CREATE, ApiTokenScope.DEPLOY_READ), " $IP ")
        assertEquals(false, changed)
        verify(changeRepository, never()).save(any(ApiTokenChange::class.java))
    }

    @Test
    fun `Bearbeiten fremder Tokens scheitert, auch als Administrator`() {
        editable()
        val admin = WebUser(user = User().apply { username = "admin" }, webUserActive = true, administratorGranted = true,
            permissions = WebUserPermissions(canUseApiTokens = true, canCreateDeployRequest = true), id = 99)
        assertFailsWith<ApiTokenException> { service.update(3L, admin, setOf(ApiTokenScope.DEPLOY_READ), IP) }
    }

    @Test
    fun `Bearbeiten verlangt IP und gueltige Adresse`() {
        editable()
        listOf(null, "", "  ", "kein-host.example", "0.0.0.0/0").forEach { ips ->
            assertFailsWith<ApiTokenException> { service.update(3L, owner(), setOf(ApiTokenScope.DEPLOY_READ), ips) }
        }
    }

    @Test
    fun `Bearbeiten nie ueber die Rechte hinaus`() {
        editable()
        assertFailsWith<ApiTokenException> { service.update(3L, owner(), emptySet(), IP) }
        assertFailsWith<ApiTokenException> { service.update(3L, owner(), setOf(ApiTokenScope.TXADMIN_TEST_CONSOLE), IP) }
        assertFailsWith<ApiTokenException> { service.update(3L, owner(), setOf(ApiTokenScope.PANEL_CHANGELOG), IP) }
        assertFailsWith<ApiTokenException> { service.update(3L, owner(canUseApiTokens = false), setOf(ApiTokenScope.DEPLOY_READ), IP) }
    }

    @Test
    fun `widerrufene und abgelaufene Tokens lassen sich nicht bearbeiten`() {
        val token = editable()
        token.revokedAt = utcNow()
        assertFailsWith<ApiTokenException> { service.update(3L, owner(), setOf(ApiTokenScope.DEPLOY_READ), IP) }
        token.revokedAt = null
        token.expiresAt = utcNow().minusMinutes(1)
        assertFailsWith<ApiTokenException> { service.update(3L, owner(), setOf(ApiTokenScope.DEPLOY_READ), IP) }
    }

    @Test
    fun `Kurzfassung nennt hinzugefuegte, entfernte Scopes und IP`() {
        val summary = ApiTokenService.changeSummary(
            setOf(ApiTokenScope.DEPLOY_CREATE, ApiTokenScope.DEPLOY_READ), setOf(ApiTokenScope.DEPLOY_READ, ApiTokenScope.DEPLOY_EDIT),
            "203.0.113.7", "198.51.100.4",
        )
        assertEquals("Scopes +deploy:edit −deploy:create; IP 203.0.113.7 → 198.51.100.4", summary)
    }
}
