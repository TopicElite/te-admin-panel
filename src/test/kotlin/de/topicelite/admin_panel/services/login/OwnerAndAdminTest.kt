package de.topicelite.admin_panel.services.login

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.anyDiscordId
import de.topicelite.admin_panel.driver.handler.WebUserAuthorizationInterceptor
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.anyBoolean
import org.mockito.Mockito.anyLong
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.mock.env.MockEnvironment
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner and admin rules (plan 2.3, `docs/owner-and-permissions.md`): owner from `panel.owners`,
 * `isAdmin = isOwner || administratorGranted`, only owners grant admin, owners are protected,
 * removal from the property applies on the next request.
 */
class OwnerAndAdminTest {

    private val env = MockEnvironment()
    private val owners = PanelOwners(env)

    private companion object {
        const val OWNER_ID = 111111111111111111L
        const val OTHER_ID = 222222222222222222L
    }

    @BeforeTest
    fun install() {
        env.setProperty(PanelOwners.PROPERTY, "$OWNER_ID")
        PanelOwners.install(owners)
    }

    @AfterTest
    fun reset() {
        PanelOwners.install(null)
        SecurityContextHolder.clearContext()
    }

    private fun webUser(discordId: Long, granted: Boolean = false, active: Boolean = true, id: Long = discordId % 1000) =
        WebUser(user = User(username = "u$discordId", discordIdLong = discordId), administratorGranted = granted,
            webUserActive = active, id = id)

    // ── panel.owners ─────────────────────────────────────────────────────────

    @Test
    fun `owners are parsed from the property and invalid entries are skipped`() {
        val invalid = mutableListOf<String>()
        assertEquals(setOf(1L, 22L, 333L), PanelOwners.parse(" 1, 22 ;333,abc, -4,,", invalid::add))
        assertEquals(listOf("abc", "-4"), invalid)
        assertEquals(emptySet(), PanelOwners.parse(null))
    }

    @Test
    fun `owner, admin, both and neither`() {
        val owner = webUser(OWNER_ID)
        val admin = webUser(OTHER_ID, granted = true)
        val both = webUser(OWNER_ID, granted = true)
        val neither = webUser(333L)

        assertTrue(owner.panelOwner && owner.administrator && !owner.administratorGranted)
        assertTrue(!admin.panelOwner && admin.administrator)
        assertTrue(both.panelOwner && both.administrator)
        assertFalse(neither.panelOwner || neither.administrator)

        assertTrue(owner.effectivePermissions().canUseApiTokens, "owners have all rights")
        assertFalse(neither.effectivePermissions().canUseApiTokens)
    }

    @Test
    fun `removal from panel owners applies on the next evaluation`() {
        val owner = webUser(OWNER_ID)
        assertTrue(owner.administrator)

        env.setProperty(PanelOwners.PROPERTY, "$OTHER_ID")
        assertFalse(owner.panelOwner)
        assertFalse(owner.administrator, "nothing was stored, so nothing is left")

        val ownerAndAdmin = webUser(OWNER_ID, granted = true)
        assertTrue(ownerAndAdmin.administrator, "the admin right granted in the panel stays")
    }

    @Test
    fun `setup adopts an owner only while the property is empty and only once`() {
        assertFalse(owners.adoptForSetup(DiscordId(OTHER_ID)), "panel.owners is set")

        env.setProperty(PanelOwners.PROPERTY, "")
        assertTrue(owners.adoptForSetup(DiscordId(OTHER_ID)))
        assertTrue(owners.isOwner(DiscordId(OTHER_ID)))
        assertEquals(OTHER_ID, owners.adoptedOwner())
        assertFalse(owners.adoptForSetup(DiscordId(333L)), "a second ID is refused")

        env.setProperty(PanelOwners.PROPERTY, "$OWNER_ID")
        assertNull(owners.adoptedOwner(), "the property wins")
    }

    // ── Granting the admin right ─────────────────────────────────────────────

    private val webUserRepository = mock(WebUserRepository::class.java)
    private val auditRepository = mock(PanelAuditEntryRepository::class.java)
    private val sessionKillService = mock(SessionKillService::class.java)
    private val grants = AdminGrantService(webUserRepository, auditRepository, sessionKillService)

    @Test
    fun `owner grants and revokes the admin right, with audit entry`() {
        val target = webUser(OTHER_ID)
        assertNull(grants.setAdministrator(webUser(OWNER_ID), target, true))
        verify(webUserRepository).updateAdministratorGranted(target.id!!, true)

        val audit = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(auditRepository).save(audit.capture())
        assertEquals(AuditKind.ADMIN, audit.value.kind)
        assertEquals("administrator:$OTHER_ID", audit.value.subject)
        assertEquals(StoredText.yesNo(false) to StoredText.yesNo(true), audit.value.oldValue to audit.value.newValue)
    }

    @Test
    fun `an admin cannot grant or revoke the admin right`() {
        val admin = webUser(OTHER_ID, granted = true)
        assertNotNull(grants.setAdministrator(admin, webUser(333L), true))
        assertNotNull(grants.setAdministrator(admin, webUser(444L, granted = true), false))
        verify(webUserRepository, never()).updateAdministratorGranted(anyLong(), anyBoolean())
    }

    @Test
    fun `owners are protected from changes in the panel`() {
        val otherOwner = 555L
        env.setProperty(PanelOwners.PROPERTY, "$OWNER_ID,$otherOwner")
        assertTrue(AdminGrantService.isProtected(webUser(otherOwner)))
        assertEquals(AdminGrantService.OWNER_HINT, grants.setAdministrator(webUser(OWNER_ID), webUser(otherOwner), true))
        assertFalse(AdminGrantService.isProtected(webUser(OTHER_ID, granted = true)))
    }

    @Test
    fun `revoking the admin right of someone without team role ends their sessions`() {
        grants.setAdministrator(webUser(OWNER_ID), webUser(OTHER_ID, granted = true, active = false), false)
        verify(sessionKillService).killSessions(DiscordId(OTHER_ID))
    }

    // ── Every request ───────────────────────────────────────────────────────

    private fun requestAs(webUser: WebUser): Pair<Boolean, MockHttpServletResponse> {
        val principal = DefaultOAuth2User(emptyList(), mapOf("id" to webUser.user.discordIdLong.toString()), "id")
        val token = OAuth2AuthenticationToken(principal, emptyList(), "discord")
        val oauth = mock(DiscordOAuth2Service::class.java)
        `when`(oauth.getWebUser(token)).thenReturn(webUser)
        SecurityContextHolder.getContext().authentication = token
        val response = MockHttpServletResponse()
        val allowed = WebUserAuthorizationInterceptor(oauth, sessionKillService)
            .preHandle(MockHttpServletRequest("GET", "/dashboard"), response, Any())
        return allowed to response
    }

    @Test
    fun `owner without team role gets in, also when blocked`() {
        assertTrue(requestAs(webUser(OWNER_ID, active = false)).first)
        assertTrue(requestAs(webUser(OWNER_ID, active = false).apply { blocked = true }).first)
        verify(sessionKillService, never()).killSessions(anyDiscordId())
    }

    @Test
    fun `owner removed from the property loses access on the next request`() {
        val former = webUser(OWNER_ID, active = false)
        env.setProperty(PanelOwners.PROPERTY, "")

        val (allowed, response) = requestAs(former)
        assertFalse(allowed)
        assertEquals("/no-access", response.redirectedUrl)
        verify(sessionKillService).killSessions(DiscordId(OWNER_ID))
    }

    @Test
    fun `blocked admin is logged out`() {
        val (allowed, _) = requestAs(webUser(OTHER_ID, granted = true).apply { blocked = true })
        assertFalse(allowed)
        verify(sessionKillService).killSessions(DiscordId(OTHER_ID))
    }

    // ── In the game (te_staff /rank, IC ban/warn) ────────────────────────────

    @Test
    fun `staff in the game follows the panel login rule`() {
        val cases = mapOf(
            "owner without team role" to webUser(OWNER_ID, active = false),
            "blocked owner" to webUser(OWNER_ID, active = false).apply { blocked = true },
            "admin without team role" to webUser(OTHER_ID, granted = true, active = false),
            "blocked admin" to webUser(OTHER_ID, granted = true).apply { blocked = true },
            "team member" to webUser(333L),
            "blocked team member" to webUser(333L).apply { blocked = true },
            "neither" to webUser(444L, active = false),
        )
        val expected = mapOf(
            "owner without team role" to true, "blocked owner" to true, "admin without team role" to true,
            "blocked admin" to false, "team member" to true, "blocked team member" to false, "neither" to false,
        )
        cases.forEach { (case, user) ->
            assertEquals(expected[case], user.activeStaff, case)
            assertEquals(requestAs(user).first, user.activeStaff, "$case: same answer as the panel login")
        }
    }

    // ── Team list (/webusers) ────────────────────────────────────────────────

    @Test
    fun `team list shows owners and admins without team role, ic-only accounts unless blocked`() {
        val cases = mapOf(
            "owner without team role" to (webUser(OWNER_ID, active = false) to true),
            "admin without team role" to (webUser(OTHER_ID, granted = true, active = false) to true),
            "blocked admin" to (webUser(OTHER_ID, granted = true).apply { blocked = true } to false),
            "team member" to (webUser(333L) to true),
            "ic-only" to (webUser(555L, active = false).apply { icOnly = true } to true),
            "blocked ic-only" to (webUser(555L, active = false).apply { icOnly = true; blocked = true } to false),
            "neither" to (webUser(444L, active = false) to false),
        )
        cases.forEach { (case, pair) -> assertEquals(pair.second, pair.first.inTeamList, case) }
    }
}
