package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.i18n.TestMessages
import de.topicelite.admin_panel.setup.SettingsClientRegistrationRepository
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Form checks, field paths and the narrowed Discord login while a link waits. */
class LoginProviderFormTest {

    private val oidc = LoginProviderForm(name = "Keycloak", clientId = "te-panel", issuerUri = "https://sso.example.com/realms/te/")

    /** The problems as the German page shows them. */
    private fun LoginProviderForm.problemTexts(): List<String> = problems().map { TestMessages.german(it) }

    @Test
    fun `a complete OIDC form has no problems and gets openid`() {
        val form = oidc.copy(scopes = "profile email")
        assertEquals(emptyList(), form.problemTexts())
        val provider = LoginProvider().also(form::applyTo)
        assertEquals("openid profile email", provider.scopes)
        assertEquals("https://sso.example.com/realms/te", provider.issuerUri, "trailing slash dropped")
        assertEquals("sub", provider.subjectClaim)
        assertNull(provider.tokenUri, "OAuth2 fields are cleared for OIDC")
    }

    @Test
    fun `missing and broken addresses are named`() {
        assertContains(oidc.copy(issuerUri = "").problemTexts(), "Issuer-URL fehlt.")
        assertTrue(oidc.copy(issuerUri = "javascript:alert(1)").problemTexts().any { "Issuer-URL" in it })
        assertTrue(oidc.copy(discoveryUri = "ftp://x").problemTexts().any { "Discovery-Adresse" in it })
        val oauth = LoginProviderForm(name = "GitHub", kind = LoginProviderKind.OAUTH2, clientId = "c")
        val problems = oauth.problemTexts()
        listOf("Adresse zum Anmelden fehlt.", "Token-Adresse fehlt.", "Adresse der Nutzerdaten fehlt.", "Feld mit der ID fehlt.")
            .forEach { assertContains(problems, it) }
    }

    @Test
    fun `team from a group needs the groups field and the group`() {
        val problems = oidc.copy(teamSource = TeamSource.SSO_GROUP).problemTexts()
        assertContains(problems, "Teamzugehörigkeit aus einer Gruppe braucht das Feld mit den Gruppen.")
        assertContains(problems, "Teamzugehörigkeit aus einer Gruppe: Gruppe fehlt.")
    }

    @Test
    fun `group mappings are lines of group = tool group`() {
        val form = oidc.copy(groupsClaim = "groups", groupMappings = "panel-support = Support\n\n a=b = Leitung \nkaputt\nx =")
        assertEquals(
            listOf(LoginProviderForm.Mapping("panel-support", "Support"), LoginProviderForm.Mapping("a=b", "Leitung")),
            form.mappings(),
        )
        val problems = form.problemTexts()
        assertTrue(problems.any { "„kaputt“" in it })
        assertTrue(problems.any { "„x =“" in it })
        assertContains(oidc.copy(groupMappings = "a = b").problemTexts(), "Gruppen-Zuordnung braucht das Feld mit den Gruppen.")
    }

    @Test
    fun `claim paths read plain keys, URL claims and nested lists`() {
        val attributes = mapOf(
            "sub" to "1",
            "https://example.com/groups" to listOf("a", "b"),
            "data" to listOf(mapOf("id" to 42, "login" to "alice")),
            "groups" to "single",
        )
        assertEquals("1", ClaimPath.text(attributes, "sub"))
        assertEquals(listOf("a", "b"), ClaimPath.list(attributes, "https://example.com/groups"))
        assertEquals("42", ClaimPath.text(attributes, "data.0.id"))
        assertEquals(listOf("single"), ClaimPath.list(attributes, "groups"))
        assertNull(ClaimPath.text(attributes, "data.1.id"))
        assertEquals("data", ClaimPath.topLevelKey("data.0.id"))
        assertEquals("https://example.com/id", ClaimPath.topLevelKey("https://example.com/id"))
    }

    @Test
    fun `while a link waits, Discord is asked for identify only`() {
        val discord = SettingsClientRegistrationRepository.discord("123456789012345678", "secret")
        val repository = ClientRegistrationRepository { id -> if (id == "discord") discord else null }
        val resolver = DiscordLinkAuthorizationRequestResolver(repository)
        fun request() = MockHttpServletRequest("GET", "/oauth2/authorization/discord").apply { servletPath = "/oauth2/authorization/discord" }

        assertEquals(setOf("identify", "guilds"), resolver.resolve(request())!!.scopes)

        val linking = request()
        PendingLink.store(linking.getSession(true)!!, PendingLink(RegistrationId("keycloak"), "Keycloak", "s", null, arrayListOf()))
        val narrowed = resolver.resolve(linking)!!
        assertEquals(setOf("identify"), narrowed.scopes)
        assertContains(narrowed.authorizationRequestUri, "scope=identify")
        assertFalse(narrowed.authorizationRequestUri.contains("guilds"))
    }
}
