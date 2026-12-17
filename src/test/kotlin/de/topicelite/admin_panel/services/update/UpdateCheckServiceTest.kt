package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.settings.DocsSettings
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import de.topicelite.admin_panel.time.SystemTime
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Switch, comparison, notice, dismissal and failures of the update check, without network. */
class UpdateCheckServiceTest {

    private val repo = "TopicElite/te-admin-panel"
    private val settings: SettingsService = mock(SettingsService::class.java)
    private var answer: ReleaseLookup = ReleaseLookup.Failed("not asked")
    private var calls = 0
    private val source = ReleaseSource { repository ->
        calls++
        assertEquals(repo, repository)
        answer
    }
    private var now = Instant.parse("2026-12-02T10:00:00Z")
    private val clock = object : Clock() {
        override fun getZone(): java.time.ZoneId = SystemTime.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant() = now
    }

    private val en = Locale.ENGLISH
    private val admin = WebUser(user = User(username = "admin", discordIdLong = 222222222222222222L), administratorGranted = true)
    private val member = WebUser(user = User(username = "member", discordIdLong = 333333333333333333L))

    @BeforeTest
    fun setUp() {
        `when`(settings.get(UpdateCheckSettings.ENABLED)).thenReturn(true)
        `when`(settings.get(UpdateCheckSettings.REPOSITORY)).thenReturn(repo)
    }

    private fun service(running: String = "1.2.0") = UpdateCheckService(settings, source, running, clock)

    private fun found(tag: String) = ReleaseLookup.Found(
        LatestRelease(SemanticVersion.parse(tag)!!, tag, "https://github.com/$repo/releases/tag/$tag"),
    )

    @Test
    fun `a newer release gives admins a notice with links, members none`() {
        answer = found("v1.3.0")
        val service = service().apply { check() }

        val notice = assertNotNull(service.notice(admin, en))
        assertEquals("1.3.0", notice.latest)
        assertEquals("1.2.0", notice.running)
        assertEquals("https://github.com/$repo/releases/tag/v1.3.0", notice.releaseUrl)
        assertEquals("https://github.com/$repo/blob/main/docs/installation.md#updating", notice.guideUrl)
        assertNull(service.notice(member, en))
        assertTrue(service.status().updateAvailable)
    }

    @Test
    fun `the guide points to the documentation website in the reader's language`() {
        `when`(settings.find(DocsSettings.WEBSITE_URL)).thenReturn("https://docs.example.org/panel")
        val service = service()

        assertEquals("https://docs.example.org/panel/installation/#updating", service.guideUrl(repo, en))
        assertEquals("https://docs.example.org/panel/de/installation/#updating", service.guideUrl(repo, Locale.GERMAN))
    }

    @Test
    fun `a fork without a website of its own gets the page in its repository`() {
        `when`(settings.find(DocsSettings.WEBSITE_URL)).thenReturn("https://topicelite.github.io/te-admin-panel/")
        val service = service()

        assertEquals("https://github.com/someone/fork/blob/main/docs/installation.md#updating", service.guideUrl("someone/fork", Locale.GERMAN))
        `when`(settings.isSet(DocsSettings.WEBSITE_URL)).thenReturn(true)
        assertEquals("https://topicelite.github.io/te-admin-panel/de/installation/#updating", service.guideUrl("someone/fork", Locale.GERMAN))
    }

    @Test
    fun `the same or an older release gives no notice`() {
        listOf("v1.2.0", "v1.1.9").forEach { tag ->
            answer = found(tag)
            val service = service().apply { check() }
            assertNull(service.notice(admin, en), tag)
            assertFalse(service.status().updateAvailable, tag)
        }
    }

    @Test
    fun `a running pre-release learns about its release`() {
        answer = found("v1.2.0")
        assertNotNull(service("1.2.0-rc.2").apply { check() }.notice(admin, en))
    }

    @Test
    fun `development builds are checked but get no dashboard notice`() {
        answer = found("v1.3.0")
        listOf("1.2.0-SNAPSHOT", "@version@", "unknown").forEach { running ->
            val service = service(running).apply { check() }
            assertNull(service.notice(admin, en), running)
            assertTrue(service.status().developmentBuild, running)
            assertEquals("v1.3.0", service.status().result?.release?.tag, running)
        }
        assertTrue(service("1.2.0-SNAPSHOT").apply { check() }.status().updateAvailable, "1.2.0-SNAPSHOT < 1.3.0")
    }

    @Test
    fun `switched off, nothing is asked and nothing shown`() {
        `when`(settings.get(UpdateCheckSettings.ENABLED)).thenReturn(false)
        answer = found("v9.0.0")
        val service = service().apply { check() }

        assertEquals(0, calls)
        assertNull(service.notice(admin, en))
        assertFalse(service.status().enabled)
        assertNull(service.status().result)
    }

    @Test
    fun `switching off after a check hides the notice at once`() {
        answer = found("v1.3.0")
        val service = service().apply { check() }
        `when`(settings.get(UpdateCheckSettings.ENABLED)).thenReturn(false)
        assertNull(service.notice(admin, en))
    }

    @Test
    fun `a failure is shown in the status and keeps the release known before`() {
        val service = service()
        answer = ReleaseLookup.Failed("GitHub nicht erreichbar (ConnectException)")
        service.check()
        assertEquals("GitHub nicht erreichbar (ConnectException)", service.status().result?.problem)
        assertNull(service.notice(admin, en))

        answer = found("v1.3.0")
        service.check()
        answer = ReleaseLookup.Failed("Rate-Limit von GitHub erreicht, nächster Versuch später")
        service.check()
        assertNotNull(service.notice(admin, en), "the last known release still counts")
        assertNotNull(service.status().result?.problem)
    }

    @Test
    fun `a notice dismissed for its version stays hidden until a newer one appears`() {
        answer = found("v1.3.0")
        val service = service().apply { check() }

        assertFalse(service.dismiss("1.4.0", "admin"), "only the offered version")
        verify(settings, never()).update(UpdateCheckService.DISMISSED, "1.4.0", "admin")
        assertTrue(service.dismiss("1.3.0", "admin"))
        verify(settings).update(UpdateCheckService.DISMISSED, "1.3.0", "admin")

        `when`(settings.find(UpdateCheckService.DISMISSED)).thenReturn("1.3.0")
        assertNull(service.notice(admin, en))

        answer = found("v1.3.1")
        service.check()
        assertEquals("1.3.1", service.notice(admin, en)?.latest)
    }

    @Test
    fun `checking by hand waits a minute between two lookups`() {
        answer = found("v1.3.0")
        val service = service()
        assertTrue(service.checkNow())
        assertFalse(service.checkNow())
        assertEquals(1, calls)
        now = now.plusSeconds(61)
        assertTrue(service.checkNow())
        assertEquals(2, calls)
        assertEquals(LocalDateTime.ofInstant(now, SystemTime.UTC), service.status().result?.checkedAt)
    }
}
