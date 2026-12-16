package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The provider part of the login: known identity, first login, linking and what groups change. */
class SsoLoginServiceTest {

    private val providers: LoginProviderRepository = mock(LoginProviderRepository::class.java)
    private val groups: LoginProviderGroupRepository = mock(LoginProviderGroupRepository::class.java)
    private val identities: UserLoginIdentityRepository = mock(UserLoginIdentityRepository::class.java)
    private val audit: PanelAuditEntryRepository = mock(PanelAuditEntryRepository::class.java)
    private val service = SsoLoginService(providers, groups, identities, audit)

    private val provider = LoginProvider(
        registrationId = "keycloak", name = "Keycloak", kind = LoginProviderKind.OIDC, clientId = "c",
        nameClaim = "preferred_username", groupsClaim = "groups", teamSource = TeamSource.SSO_GROUP, teamGroup = "panel-team", id = 7,
    ).also { `when`(providers.findByRegistrationId("keycloak")).thenReturn(it) }

    private val alice = User(username = "Alice", discordIdLong = 111L, id = 1)
    private val bob = User(username = "Bob", discordIdLong = 222L, id = 2)

    private fun claims(subject: String = "kc-alice", vararg groupNames: String) =
        mapOf("sub" to subject, "preferred_username" to "alice", "groups" to groupNames.toList())

    @Test
    fun `an unknown or switched-off provider is rejected`() {
        assertEquals(ProviderLogin.Rejected(LoginError.PROVIDER), service.onProviderLogin(RegistrationId("nobody"), claims()))
        provider.enabled = false
        assertEquals(ProviderLogin.Rejected(LoginError.PROVIDER), service.onProviderLogin(RegistrationId("keycloak"), claims()))
    }

    @Test
    fun `no subject, no login`() {
        assertEquals(ProviderLogin.Rejected(LoginError.NO_SUBJECT), service.onProviderLogin(RegistrationId("keycloak"), mapOf("preferred_username" to "alice")))
    }

    @Test
    fun `first login waits for Discord with name and groups`() {
        val result = assertIs<ProviderLogin.LinkRequired>(service.onProviderLogin(RegistrationId("keycloak"), claims("kc-alice", "panel-team")))
        assertEquals("kc-alice", result.pending.subject)
        assertEquals("alice", result.pending.displayName)
        assertEquals(listOf("panel-team"), result.pending.groups)
        assertFalse(result.pending.toString().contains("kc-alice"), "the subject stays out of log lines")
    }

    @Test
    fun `a linked identity logs in as its Discord ID and records the team group`() {
        val identity = UserLoginIdentity(user = alice, provider = "keycloak", subject = "kc-alice", id = 5)
        `when`(identities.findByProviderAndSubject("keycloak", "kc-alice")).thenReturn(identity)

        val result = assertIs<ProviderLogin.Known>(service.onProviderLogin(RegistrationId("keycloak"), claims("kc-alice", "panel-team")))

        assertEquals(DiscordId(111L), result.discordId)
        assertTrue(result.context.inTeamGroup)
        assertTrue(identity.teamMember)
        assertTrue(identity.lastLoginAt != null)
    }

    @Test
    fun `linking stores the identity and audits it`() {
        val result = service.completeLink(pending(), alice, "Alice (111)")

        assertIs<LinkResult.Linked>(result)
        val saved = ArgumentCaptor.forClass(UserLoginIdentity::class.java)
        verify(identities).saveAndFlush(saved.capture())
        assertEquals("kc-alice", saved.value.subject)
        assertEquals(alice, saved.value.user)
        assertTrue(saved.value.teamMember)
        val entry = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(audit).save(entry.capture())
        assertEquals(AuditKind.LOGIN, entry.value.kind)
        assertEquals("identity:keycloak:111", entry.value.subject)
    }

    @Test
    fun `an identity linked to someone else is not taken over`() {
        `when`(identities.findByProviderAndSubject("keycloak", "kc-alice"))
            .thenReturn(UserLoginIdentity(user = bob, provider = "keycloak", subject = "kc-alice"))

        assertEquals(LinkResult.Rejected(LoginError.IDENTITY_TAKEN), service.completeLink(pending(), alice, "Alice (111)"))
        verify(identities, never()).saveAndFlush(any<UserLoginIdentity>())
    }

    @Test
    fun `a Discord account keeps its first identity of a provider`() {
        `when`(identities.findByUserIdAndProvider(1L, "keycloak"))
            .thenReturn(UserLoginIdentity(user = alice, provider = "keycloak", subject = "kc-old"))

        assertEquals(LinkResult.Rejected(LoginError.DISCORD_TAKEN), service.completeLink(pending(), alice, "Alice (111)"))
    }

    @Test
    fun `an expired link is refused`() {
        val old = pending().copy(createdAt = Instant.now().minus(PendingLink.TTL).minusSeconds(1))
        assertEquals(LinkResult.Rejected(LoginError.LINK_EXPIRED), service.completeLink(old, alice, "Alice (111)"))
    }

    @Test
    fun `groups pick the first mapped tool group and the team flag`() {
        val support = ToolPermissionGroup(name = "Support", id = 10)
        val leads = ToolPermissionGroup(name = "Leitung", id = 11)
        `when`(groups.findAllByProviderIdOrderBySortOrderAscIdAsc(7L)).thenReturn(listOf(
            LoginProviderGroup(provider = provider, groupName = "panel-lead", toolGroup = leads, sortOrder = 0),
            LoginProviderGroup(provider = provider, groupName = "panel-support", toolGroup = support, sortOrder = 1),
        ))
        val webUser = WebUser(user = alice)

        service.applyTo(context("panel-team", "panel-support", "panel-lead"), webUser)
        assertEquals(leads, webUser.toolPermissionGroup)
        assertTrue(webUser.webUserActive)

        service.applyTo(context("panel-support"), webUser)
        assertEquals(support, webUser.toolPermissionGroup)
        assertFalse(webUser.webUserActive, "out of the team group, no Discord team role")

        service.applyTo(context(), webUser)
        assertNull(webUser.toolPermissionGroup, "a tool group from a mapping goes with the group")

        val entries = ArgumentCaptor.forClass(PanelAuditEntry::class.java)
        verify(audit, times(3)).save(entries.capture())
        assertEquals(listOf(AuditKind.RIGHTS), entries.allValues.map { it.kind }.distinct())
        assertEquals("member:111:tool-group", entries.allValues.first().subject)
        assertEquals(listOf(null to "Leitung", "Leitung" to "Support", "Support" to null),
            entries.allValues.map { it.oldValue to it.newValue })
        assertTrue(entries.allValues.all { it.changedBy == "login provider keycloak" })
    }

    @Test
    fun `a hand-picked tool group outside the mappings stays`() {
        val support = ToolPermissionGroup(name = "Support", id = 10)
        val manual = ToolPermissionGroup(name = "Entwicklung", id = 12)
        `when`(groups.findAllByProviderIdOrderBySortOrderAscIdAsc(7L))
            .thenReturn(listOf(LoginProviderGroup(provider = provider, groupName = "panel-support", toolGroup = support)))
        val webUser = WebUser(user = alice, toolPermissionGroup = manual, discordRoles = mutableSetOf(99L))

        service.applyTo(context("other"), webUser)

        assertEquals(manual, webUser.toolPermissionGroup)
        assertTrue(webUser.webUserActive, "a Discord team role still counts")
    }

    private fun pending() = PendingLink(RegistrationId("keycloak"), "Keycloak", "kc-alice", "alice", arrayListOf("panel-team"))

    private fun context(vararg groupNames: String) =
        SsoContext(RegistrationId("keycloak"), "Keycloak", TeamSource.SSO_GROUP, "panel-team" in groupNames, groupNames.toList())
}
