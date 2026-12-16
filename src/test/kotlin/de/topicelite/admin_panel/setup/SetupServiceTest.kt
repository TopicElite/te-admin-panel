package de.topicelite.admin_panel.setup

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.i18n.PanelLocaleResolver
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TimeZoneSettings
import de.topicelite.admin_panel.setup.SetupService.ProbeResult
import de.topicelite.admin_panel.setup.SetupService.RedeemResult
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.mock.env.MockEnvironment
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * First-run setup and recovery (plan 2.10, S3): code handling, setup session, probe login, adoption
 * of an owner, recovery and the setup-mode filter.
 */
class SetupServiceTest {

    @TempDir
    lateinit var dataDir: Path

    private class MutableClock(var instant: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Europe/Berlin")
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = instant
        fun advance(duration: Duration) {
            instant = instant.plus(duration)
        }
    }

    private val clock = MutableClock(Instant.parse("2026-12-01T10:00:00Z"))
    private val env = MockEnvironment()
    private val owners = PanelOwners(env)
    private val rows = mutableListOf<SetupCode>()
    private val audits = mutableListOf<PanelAuditEntry>()
    private val repository = mock(SetupCodeRepository::class.java)
    private val auditRepository = mock(PanelAuditEntryRepository::class.java)
    private val settings = mock(SettingsService::class.java)
    private val registrations = mock(SettingsClientRegistrationRepository::class.java)
    private var configured = false
    private lateinit var service: SetupService

    private companion object {
        const val OWNER_ID = 111111111111111111L
        const val STRANGER_ID = 999999999999999999L
        const val IP = "198.51.100.4"
    }

    @BeforeTest
    fun setUp() {
        env.setProperty(SetupService.DATA_DIR_PROPERTY, dataDir.toString())
        env.setProperty(PanelOwners.PROPERTY, "$OWNER_ID")
        `when`(repository.save(any(SetupCode::class.java))).thenAnswer { call ->
            val code = call.getArgument<SetupCode>(0)
            if (code.id == null) {
                code.id = rows.size + 1L
                rows += code
            }
            code
        }
        `when`(repository.findFirstByOrderByIdDesc()).thenAnswer { rows.lastOrNull() }
        `when`(auditRepository.save(any(PanelAuditEntry::class.java))).thenAnswer { call ->
            call.getArgument<PanelAuditEntry>(0).also { audits += it }
        }
        `when`(registrations.isConfigured()).thenAnswer { configured }
        service = SetupService(repository, auditRepository, settings, registrations, owners,
            SetupAttemptLimiter { clock.instant() }, env, clock)
    }

    @AfterTest
    fun reset() {
        PanelOwners.install(null)
    }

    private fun issueCode(): String = service.issue(SetupPurpose.SETUP)

    private fun grantedSession(code: String = issueCode()): MockHttpSession =
        MockHttpSession().also { assertEquals(RedeemResult.Ok, service.redeem(code, IP, it)) }

    // ── Code ─────────────────────────────────────────────────────────────────

    @Test
    fun `setup mode issues a code into the log and a 0600 file, the database keeps only the hash`() {
        service.onStartup()
        assertTrue(service.isSetupMode())

        val file = dataDir.resolve(SetupService.CODE_FILE)
        val code = Files.readString(file).trim()
        assertEquals(26 + 6, code.length, "128 bit as Base32 in groups of four")
        assertEquals(SetupService.hash(code), rows.single().codeHash)
        assertNotEquals(code, rows.single().codeHash)
        if (file.fileSystem.supportedFileAttributeViews().contains("posix")) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
        }
        assertTrue(service.isAvailable(null))
        assertEquals(AuditKind.SETUP, audits.single().kind)
    }

    @Test
    fun `a wrong code is refused`() {
        issueCode()
        assertEquals(RedeemResult.Wrong, service.redeem("AAAA-BBBB", IP, MockHttpSession()))
    }

    @Test
    fun `the code is accepted in any grouping and only once`() {
        val code = issueCode()
        val session = grantedSession(code.lowercase().replace("-", " "))
        assertTrue(service.hasGrant(session))
        assertFalse(Files.exists(dataDir.resolve(SetupService.CODE_FILE)), "file is removed once redeemed")

        assertEquals(RedeemResult.AlreadyUsed, service.redeem(code, IP, MockHttpSession()))
    }

    @Test
    fun `an unused code expires after 24 hours`() {
        val code = issueCode()
        clock.advance(Duration.ofHours(24).plusSeconds(1))
        assertEquals(RedeemResult.Expired, service.redeem(code, IP, MockHttpSession()))
    }

    @Test
    fun `wrong codes lock the IP with a growing lock`() {
        val code = issueCode()
        repeat(4) { assertEquals(RedeemResult.Wrong, service.redeem("WRONG$it", IP, MockHttpSession())) }
        assertEquals(RedeemResult.Locked(60), service.redeem("WRONG5", IP, MockHttpSession()))
        assertIs<RedeemResult.Locked>(service.redeem(code, IP, MockHttpSession()), "even the right code waits")
        assertEquals(RedeemResult.Wrong, service.redeem("X", "203.0.113.9", MockHttpSession()), "other IPs are not affected")

        clock.advance(Duration.ofSeconds(61))
        repeat(4) { service.redeem("WRONG$it", IP, MockHttpSession()) }
        assertEquals(RedeemResult.Locked(120), service.redeem("WRONG5", IP, MockHttpSession()))

        clock.advance(Duration.ofSeconds(121))
        assertEquals(RedeemResult.Ok, service.redeem(code, IP, MockHttpSession()))
    }

    @Test
    fun `the setup session lasts 30 minutes`() {
        val session = grantedSession()
        clock.advance(Duration.ofMinutes(29))
        assertTrue(service.hasGrant(session))
        clock.advance(Duration.ofMinutes(2))
        assertFalse(service.hasGrant(session))
        assertEquals(SetupService.SESSION_EXPIRED, service.saveDiscord(session, "123456789012345678", "secret"))
    }

    // ── Login provider ───────────────────────────────────────────────────────

    @Test
    fun `the login provider needs the setup session and a valid client id`() {
        issueCode()
        assertEquals(SetupService.SESSION_EXPIRED, service.saveDiscord(MockHttpSession(), "123456789012345678", "s"))

        val session = grantedSession(service.issue(SetupPurpose.SETUP))
        assertNotNull(service.saveDiscord(session, "not-a-number", "s"))
        assertNotNull(service.saveDiscord(session, "123456789012345678", ""), "no secret stored yet")
        verify(settings, never()).update(LoginSettings.DISCORD_CLIENT_ID, "123456789012345678", SetupService.SETUP_ACTOR)

        assertNull(service.saveDiscord(session, "123456789012345678", "s3cret"))
        verify(settings).update(LoginSettings.DISCORD_CLIENT_ID, "123456789012345678", SetupService.SETUP_ACTOR)
        verify(settings).update(LoginSettings.DISCORD_CLIENT_SECRET, "s3cret", SetupService.SETUP_ACTOR)
    }

    // ── Probe login ──────────────────────────────────────────────────────────

    @Test
    fun `probe login with a foreign id does not complete the setup`() {
        val session = grantedSession()
        configured = true
        assertEquals(ProbeResult.REJECTED, service.onProbeLogin(session, STRANGER_ID))
        assertEquals(STRANGER_ID, service.probeId(session))
        assertTrue(service.hasGrant(session), "the setup goes on")
        assertNotNull(service.openFlow())
        assertFalse(service.adoptProbeId(session), "panel.owners is not empty")
        assertFalse(owners.isOwner(DiscordId(STRANGER_ID)))
    }

    @Test
    fun `probe login of an owner completes the setup and setup answers 404 afterwards`() {
        val session = grantedSession()
        configured = true
        assertEquals(ProbeResult.COMPLETED, service.onProbeLogin(session, OWNER_ID))
        assertNull(service.openFlow())
        assertFalse(service.hasGrant(session))
        assertFalse(service.isAvailable(session))
        assertEquals(StoredText.of("stored.setup.probe-completed", OWNER_ID.toString()), audits.last().newValue)
        verify(settings, never()).update(LanguageSettings.DEFAULT_LANGUAGE, "en", SetupService.SETUP_ACTOR)
    }

    // ── System language ──────────────────────────────────────────────────────

    @Test
    fun `the language picked in the setup is stored with the code, not with the probe login`() {
        val session = MockHttpSession()
        assertFalse(service.chooseLanguage(session, "fr"), "only languages of the panel")
        assertTrue(service.chooseLanguage(session, "de"))
        assertEquals("de", session.getAttribute(PanelLocaleResolver.SETUP_LANGUAGE), "the page switches at once")
        verify(settings, never()).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR)

        assertEquals(RedeemResult.Ok, service.redeem(issueCode(), IP, session))
        verify(settings).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR)

        configured = true
        assertEquals(ProbeResult.COMPLETED, service.onProbeLogin(session, OWNER_ID))
        verify(settings).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR) // still once
        assertNull(session.getAttribute(PanelLocaleResolver.SETUP_LANGUAGE), "from now on the setting decides")
    }

    @Test
    fun `picks after the code are stored at once, picks without the code never`() {
        val stranger = MockHttpSession()
        issueCode()
        assertTrue(service.chooseTimeZone(stranger, "America/New_York"))
        verify(settings, never()).update(TimeZoneSettings.TIME_ZONE, "America/New_York", SetupService.SETUP_ACTOR)

        val session = grantedSession(service.issue(SetupPurpose.SETUP))
        assertTrue(service.chooseTimeZone(session, "Europe/Berlin"))
        assertTrue(service.chooseLanguage(session, "de"))
        verify(settings).update(TimeZoneSettings.TIME_ZONE, "Europe/Berlin", SetupService.SETUP_ACTOR)
        verify(settings).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR)
    }

    @Test
    fun `without a pick the shown language and the suggested zone are stored with the code`() {
        val session = MockHttpSession()
        assertEquals(RedeemResult.Ok, service.redeem(issueCode(), IP, session, "de", "America/New_York"))
        verify(settings).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR)
        verify(settings).update(TimeZoneSettings.TIME_ZONE, "America/New_York", SetupService.SETUP_ACTOR)

        // A later pick overwrites the suggestion
        assertTrue(service.chooseTimeZone(session, "Europe/Berlin"))
        verify(settings).update(TimeZoneSettings.TIME_ZONE, "Europe/Berlin", SetupService.SETUP_ACTOR)
    }

    @Test
    fun `an own pick beats the shown values, unknown values are ignored`() {
        val session = MockHttpSession()
        service.chooseLanguage(session, "de")
        service.chooseTimeZone(session, "Europe/Berlin")
        assertEquals(RedeemResult.Ok, service.redeem(issueCode(), IP, session, "en", "America/New_York"))
        verify(settings).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR)
        verify(settings).update(TimeZoneSettings.TIME_ZONE, "Europe/Berlin", SetupService.SETUP_ACTOR)
        verify(settings, never()).update(TimeZoneSettings.TIME_ZONE, "America/New_York", SetupService.SETUP_ACTOR)

        val other = MockHttpSession()
        assertEquals(RedeemResult.Ok, service.redeem(service.issue(SetupPurpose.SETUP), IP, other, "fr", "Mars/Olympus"))
        verify(settings, never()).update(LanguageSettings.DEFAULT_LANGUAGE, "fr", SetupService.SETUP_ACTOR)
        verify(settings, never()).update(TimeZoneSettings.TIME_ZONE, "Mars/Olympus", SetupService.SETUP_ACTOR)
    }

    @Test
    fun `shown values never replace a stored setting, e g during a recovery`() {
        `when`(settings.isSet(LanguageSettings.DEFAULT_LANGUAGE)).thenReturn(true)
        `when`(settings.isSet(TimeZoneSettings.TIME_ZONE)).thenReturn(true)
        val session = MockHttpSession()
        assertEquals(RedeemResult.Ok, service.redeem(service.issue(SetupPurpose.RECOVERY), IP, session, "de", "America/New_York"))
        verify(settings, never()).update(LanguageSettings.DEFAULT_LANGUAGE, "de", "Wiederherstellung (Code)")
        verify(settings, never()).update(TimeZoneSettings.TIME_ZONE, "America/New_York", "Wiederherstellung (Code)")
    }

    // ── Two browsers (ERR-001) ───────────────────────────────────────────────

    @Test
    fun `the first owner login in another browser completes the setup, language and time zone stay`() {
        val browserA = MockHttpSession()
        service.chooseLanguage(browserA, "de")
        service.chooseTimeZone(browserA, "Europe/Berlin")
        assertEquals(RedeemResult.Ok, service.redeem(issueCode(), IP, browserA))
        assertNull(service.saveDiscord(browserA, "123456789012345678", "s3cret"))
        configured = true

        val browserB = MockHttpSession()
        assertEquals(ProbeResult.COMPLETED, service.onProbeLogin(browserB, OWNER_ID))

        assertNotNull(rows.last().completedAt)
        assertNull(service.openFlow())
        assertFalse(service.hasGrant(browserA), "the grant of browser A ends with the flow")
        assertEquals(StoredText.of("stored.setup.other-session", OWNER_ID.toString()), audits.last().newValue)
        verify(settings).update(LanguageSettings.DEFAULT_LANGUAGE, "de", SetupService.SETUP_ACTOR)
        verify(settings).update(TimeZoneSettings.TIME_ZONE, "Europe/Berlin", SetupService.SETUP_ACTOR)
    }

    @Test
    fun `another browser completes nothing for a stranger, an unredeemed code, a recovery or adopted owners`() {
        val browserA = grantedSession()
        configured = true
        assertEquals(ProbeResult.NOT_SETUP, service.onProbeLogin(MockHttpSession(), STRANGER_ID))
        assertNotNull(service.openFlow(), "a stranger's login leaves the flow open")
        assertTrue(service.hasGrant(browserA))

        val recovery = grantedSession(service.issue(SetupPurpose.RECOVERY))
        assertEquals(ProbeResult.NOT_SETUP, service.onProbeLogin(MockHttpSession(), OWNER_ID), "owners keep logging in during a recovery")
        assertTrue(service.hasGrant(recovery))

        service.issue(SetupPurpose.SETUP) // fresh code, not redeemed yet
        assertEquals(ProbeResult.NOT_SETUP, service.onProbeLogin(MockHttpSession(), OWNER_ID), "nobody entered the code")
        assertNotNull(service.openFlow())

        env.setProperty(PanelOwners.PROPERTY, "")
        val withCode = grantedSession(service.issue(SetupPurpose.SETUP))
        assertEquals(ProbeResult.ADOPTION_OFFERED, service.onProbeLogin(withCode, STRANGER_ID))
        assertEquals(ProbeResult.NOT_SETUP, service.onProbeLogin(MockHttpSession(), STRANGER_ID), "adoption only in the session with the code")
        assertNotNull(service.openFlow())
    }

    @Test
    fun `with empty owners the setup adopts the probe id until the next restart`() {
        env.setProperty(PanelOwners.PROPERTY, "")
        val session = grantedSession()
        configured = true
        assertEquals(ProbeResult.ADOPTION_OFFERED, service.onProbeLogin(session, STRANGER_ID))
        assertFalse(owners.isOwner(DiscordId(STRANGER_ID)))

        assertTrue(service.adoptProbeId(session))
        assertTrue(owners.isOwner(DiscordId(STRANGER_ID)))
        assertNull(service.openFlow())
        assertFalse(service.isAvailable(MockHttpSession()))

        val afterRestart = PanelOwners(env)
        assertFalse(afterRestart.isOwner(DiscordId(STRANGER_ID)), "kept in memory only")
    }

    @Test
    fun `a normal login is no probe login`() {
        issueCode()
        assertEquals(ProbeResult.NOT_SETUP, service.onProbeLogin(MockHttpSession(), STRANGER_ID))
        assertEquals(ProbeResult.NOT_SETUP, service.onProbeLogin(null, OWNER_ID))
    }

    // ── Start, pre-fill and recovery ─────────────────────────────────────────

    @Test
    fun `pre-filled login provider skips the setup`() {
        configured = true
        service.onStartup()
        assertTrue(rows.isEmpty())
        assertFalse(service.isSetupMode())
        assertFalse(service.isAvailable(null))
        assertFalse(Files.exists(dataDir.resolve(SetupService.CODE_FILE)))
    }

    @Test
    fun `a restart replaces an unfinished setup code`() {
        service.onStartup()
        val first = rows.single()
        service.onStartup()
        assertNotNull(first.invalidatedAt)
        assertEquals(2, rows.size)
        assertTrue(rows.last().open)
    }

    @Test
    fun `recover file issues a recovery code and is removed`() {
        configured = true
        Files.writeString(dataDir.resolve(SetupService.RECOVER_FILE), "")
        service.onStartup()

        assertEquals(SetupPurpose.RECOVERY, rows.single().purpose)
        assertFalse(Files.exists(dataDir.resolve(SetupService.RECOVER_FILE)))
        assertTrue(Files.exists(dataDir.resolve(SetupService.CODE_FILE)))
        assertFalse(service.isSetupMode(), "the panel keeps working during a recovery")
        assertTrue(service.isAvailable(null))
        assertEquals(AuditKind.RECOVERY, audits.single().kind)

        val session = grantedSession(Files.readString(dataDir.resolve(SetupService.CODE_FILE)).trim())
        `when`(settings.isSet(LoginSettings.DISCORD_CLIENT_SECRET)).thenReturn(true)
        assertNull(service.saveDiscord(session, "123456789012345678", ""), "a stored secret may be kept")
        verify(settings, never()).update(LoginSettings.DISCORD_CLIENT_SECRET, "", "Wiederherstellung (Code)")
    }

    @Test
    fun `recover property issues a recovery code, the next normal start closes it`() {
        configured = true
        env.setProperty(SetupService.RECOVER_PROPERTY, "true")
        service.onStartup()
        assertEquals(SetupPurpose.RECOVERY, service.purpose())

        env.setProperty(SetupService.RECOVER_PROPERTY, "false")
        service.onStartup()
        assertNull(service.openFlow())
        assertFalse(service.isAvailable(null))
    }

    // ── Setup mode filter ────────────────────────────────────────────────────

    private fun filter(path: String): MockHttpServletResponse {
        val response = MockHttpServletResponse()
        SetupModeFilter(service).doFilter(MockHttpServletRequest("GET", path), response) { _, _ -> }
        return response
    }

    @Test
    fun `setup mode sends every page to setup`() {
        assertEquals("/setup", filter("/dashboard").redirectedUrl)
        assertEquals("/setup", filter("/login").redirectedUrl)
        assertEquals(503, filter("/api/fivem/players").status)
        assertNull(filter("/setup").redirectedUrl)
        assertNull(filter("/css/main.css").redirectedUrl)

        configured = true
        assertNull(filter("/dashboard").redirectedUrl)
    }
}
