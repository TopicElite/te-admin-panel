package de.topicelite.admin_panel.setup

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.settings.InvalidSettingValue
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelLocaleResolver
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.TimeZoneSettings
import de.topicelite.admin_panel.settings.LoginSettings
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService
import jakarta.servlet.http.HttpSession
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.env.Environment
import org.springframework.stereotype.Service
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime

/**
 * First-run setup and recovery (`docs/owner-and-permissions.md`, plan 2.10, security measure S3).
 *
 * - **Setup mode** = no login provider configured. [SetupModeFilter] sends every page to `/setup`.
 * - On start the panel issues a **setup code** (128 bit) if it is in setup mode or a recovery was
 *   requested (file `<panel.data-dir>/recover` or `--panel.recover=true`). The code goes to the log
 *   and to `<panel.data-dir>/setup-code` (0600); the database keeps only its SHA-256 hash.
 * - The first step is the **system language** (`general.language`, default English): picked in the page, it holds
 *   for this session at once and is stored as soon as the session holds the code (on redeeming it, later picks at
 *   once), like every other setting (audit log). The same step offers the **system time zone** (`general.time-zone`,
 *   suggested from the browser), stored the same way. Without the code a pick changes nothing but this page.
 * - The first correct entry redeems the code and opens a **setup session** of 30 minutes in the
 *   HTTP session. It only allows configuring the login provider. Unused codes expire after 24 h.
 *   Wrong entries are limited per IP ([SetupAttemptLimiter]).
 * - The **probe login** completes the setup only for an owner. With an empty `panel.owners` the
 *   setup may adopt the probe ID until the next restart ([PanelOwners.adoptForSetup]) — only in the
 *   session that holds the code. The first login of an owner listed in `panel.owners` completes a flow
 *   whose code was redeemed in any session (another browser): the owner is proven by Discord and named by
 *   the operator, and completing only closes the flow.
 * - Afterwards `/setup` answers 404. Every step is written to the audit log.
 */
@Service
class SetupService internal constructor(
    private val repository: SetupCodeRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val settings: SettingsService,
    private val registrations: SettingsClientRegistrationRepository,
    private val owners: PanelOwners,
    private val limiter: SetupAttemptLimiter,
    private val environment: Environment,
    private val clock: Clock,
) {
    @Autowired
    constructor(
        repository: SetupCodeRepository,
        auditRepository: PanelAuditEntryRepository,
        settings: SettingsService,
        registrations: SettingsClientRegistrationRepository,
        owners: PanelOwners,
        limiter: SetupAttemptLimiter,
        environment: Environment,
    ) : this(repository, auditRepository, settings, registrations, owners, limiter, environment, Clock.systemUTC())

    private val log = LoggerFactory.getLogger(javaClass)

    sealed interface RedeemResult {
        data object Ok : RedeemResult
        data object Wrong : RedeemResult
        data object Expired : RedeemResult
        data object AlreadyUsed : RedeemResult
        data object NoCode : RedeemResult
        data class Locked(val seconds: Long) : RedeemResult
    }

    enum class ProbeResult {
        /** Not a login from a setup session: normal login. */
        NOT_SETUP,

        /** Owner logged in, setup completed. */
        COMPLETED,

        /** `panel.owners` is empty: the setup may adopt this ID. */
        ADOPTION_OFFERED,

        /** ID is not in `panel.owners`. */
        REJECTED,
    }

    // ── Start ─────────────────────────────────────────────────────────────────────────────

    @EventListener(ApplicationReadyEvent::class)
    fun onStartup() {
        val recover = recoveryRequested()
        when {
            recover -> {
                issue(if (registrations.isConfigured()) SetupPurpose.RECOVERY else SetupPurpose.SETUP)
                deleteQuietly(dataDir().resolve(RECOVER_FILE))
            }
            isSetupMode() -> issue(SetupPurpose.SETUP)
            else -> closeOpenFlow()
        }
    }

    /** Invalidates any open flow, stores the hash of a new code and writes the code to log and file. */
    fun issue(purpose: SetupPurpose): String {
        closeOpenFlow()
        val code = generateCode()
        val now = now()
        repository.save(SetupCode(purpose = purpose, codeHash = hash(code), createdAt = now, expiresAt = now.plus(CODE_VALIDITY)))
        val file = writeCodeFile(code)
        audit(purpose, StoredText.of(if (purpose == SetupPurpose.RECOVERY) "stored.recovery.code-created" else "stored.setup.code-created"), "System")
        val where = file?.let { " It is also in $it." } ?: ""
        // One line: the panel's log output escapes line breaks (configs/SafeLogConverters.kt).
        log.warn(
            "{} required. Open /setup and enter this code (valid for 24 hours, single use): {}{}",
            if (purpose == SetupPurpose.RECOVERY) "Recovery" else "First-run setup", code, where,
        )
        return code
    }

    // ── State ─────────────────────────────────────────────────────────────────────────────

    /** No login provider configured: every page leads to `/setup`. */
    fun isSetupMode(): Boolean = !registrations.isConfigured()

    fun openFlow(): SetupCode? = repository.findFirstByOrderByIdDesc()?.takeIf { it.open }

    /** Whether `/setup` exists for this visitor; otherwise it answers 404. */
    fun isAvailable(session: HttpSession?): Boolean {
        if (isSetupMode()) return true
        val flow = openFlow() ?: return false
        if (hasGrant(session)) return true
        return flow.redeemedAt == null && now().isBefore(flow.expiresAt)
    }

    /** The session redeemed the code of the open flow less than 30 minutes ago. */
    fun hasGrant(session: HttpSession?): Boolean {
        if (session == null) return false
        val flowId = session.getAttribute(ATTR_FLOW) as? Long ?: return false
        val until = session.getAttribute(ATTR_UNTIL) as? Long ?: return false
        val flow = openFlow() ?: return false
        return flow.id == flowId && clock.millis() < until
    }

    fun purpose(): SetupPurpose? = openFlow()?.purpose

    /** Discord ID of a probe login that did not complete the setup. */
    fun probeId(session: HttpSession?): Long? = session?.getAttribute(ATTR_PROBE_ID) as? Long

    // ── Steps ─────────────────────────────────────────────────────────────────────────────

    /**
     * First step: the system language. Holds for this session at once ([PanelLocaleResolver.SETUP_LANGUAGE]) and is
     * stored as `general.language` once the session holds the code ([storeChoices]). Without the code it changes
     * nothing but this visitor's page.
     */
    fun chooseLanguage(session: HttpSession, tag: String): Boolean {
        val language = PanelLanguage.fromTag(tag) ?: return false
        session.setAttribute(PanelLocaleResolver.SETUP_LANGUAGE, language.tag)
        storeIfGranted(session, ::saveChosenLanguage)
        return true
    }

    /**
     * First step, second field: the system time zone (`general.time-zone`). Kept in the session like the language
     * and stored the same way; `false` for an unknown zone.
     */
    fun chooseTimeZone(session: HttpSession, zone: String): Boolean {
        val parsed = TimeZoneSettings.TIME_ZONE.parse(zone).getOrNull() ?: return false
        session.setAttribute(SETUP_TIME_ZONE, parsed)
        storeIfGranted(session, ::saveChosenTimeZone)
        return true
    }

    /** The time zone picked in the first step, `null` = none picked yet. */
    fun chosenTimeZone(session: HttpSession?): String? = session?.getAttribute(SETUP_TIME_ZONE) as? String

    /**
     * Redeems the code. [shownLanguage] and [shownTimeZone] are what the page showed in the first step without a
     * click — the language the page was in and the zone suggested from the browser. Without a pick of its own the
     * session takes them over, and they are stored like a pick, but only where the setting is still unset: a
     * recovery or a value pre-set by the operator stays. A later pick overwrites them as usual.
     */
    fun redeem(
        rawCode: String,
        ip: String,
        session: HttpSession,
        shownLanguage: String? = null,
        shownTimeZone: String? = null,
    ): RedeemResult {
        limiter.lockedFor(ip)?.let { return RedeemResult.Locked(it) }
        val flow = openFlow()
        if (flow == null || !matches(flow, rawCode)) {
            return limiter.recordFailure(ip)?.let { RedeemResult.Locked(it) }
                ?: if (flow == null) RedeemResult.NoCode else RedeemResult.Wrong
        }
        if (flow.redeemedAt != null) return RedeemResult.AlreadyUsed
        if (!now().isBefore(flow.expiresAt)) return RedeemResult.Expired

        flow.redeemedAt = now()
        repository.save(flow)
        limiter.recordSuccess(ip)
        session.setAttribute(ATTR_FLOW, flow.id)
        session.setAttribute(ATTR_UNTIL, clock.millis() + SESSION_VALIDITY.toMillis())
        session.removeAttribute(ATTR_PROBE_ID)
        deleteQuietly(dataDir().resolve(CODE_FILE))
        audit(flow.purpose, StoredText.of("stored.setup.code-redeemed", ip), actor(flow.purpose))
        adoptShown(session, shownLanguage, shownTimeZone)
        storeChoices(session, actor(flow.purpose))
        return RedeemResult.Ok
    }

    /**
     * Stores the Discord OAuth2 client. A blank secret keeps a stored one (recovery of the client ID
     * only). Returns the problem for the user, `null` on success.
     */
    fun saveDiscord(session: HttpSession, clientId: String, clientSecret: String): UiMessage? {
        if (!hasGrant(session)) return SESSION_EXPIRED
        val flow = openFlow() ?: return SESSION_EXPIRED
        (LoginSettings.DISCORD_CLIENT_ID.parse(clientId).exceptionOrNull() as? InvalidSettingValue)?.let { return it.userMessage }
        if (clientId.isBlank()) return UiMessage("setup.error.client-id-missing")
        if (clientSecret.isBlank() && !settings.isSet(LoginSettings.DISCORD_CLIENT_SECRET)) return UiMessage("setup.error.client-secret-missing")

        val actor = actor(flow.purpose)
        settings.update(LoginSettings.DISCORD_CLIENT_ID, clientId, actor)?.let { return it }
        if (clientSecret.isNotBlank()) settings.update(LoginSettings.DISCORD_CLIENT_SECRET, clientSecret, actor)?.let { return it }
        session.removeAttribute(ATTR_PROBE_ID)
        audit(flow.purpose, StoredText.of("stored.setup.discord-saved"), actor)
        return null
    }

    /**
     * Called by the login success handler for every OAuth2 login. In the session that holds the code it is the
     * probe login; in any other session only an owner's login counts, and only for a flow whose code was redeemed
     * and whose login provider works — it completes the flow ([completeFromOtherSession]).
     */
    fun onProbeLogin(session: HttpSession?, discordId: Long): ProbeResult {
        if (session == null || !hasGrant(session)) return completeFromOtherSession(discordId)
        val flow = openFlow() ?: return ProbeResult.NOT_SETUP
        if (owners.isOwner(DiscordId.orNull(discordId))) {
            complete(flow, session, StoredText.of("stored.setup.probe-completed", discordId.toString()))
            return ProbeResult.COMPLETED
        }
        session.setAttribute(ATTR_PROBE_ID, discordId)
        audit(flow.purpose, StoredText.of("stored.setup.probe-refused", discordId.toString(), PanelOwners.ENV_NAME), actor(flow.purpose))
        return if (owners.unset()) ProbeResult.ADOPTION_OFFERED else ProbeResult.REJECTED
    }

    /** Adopts the probe ID as owner until the next restart; only while `panel.owners` is empty. */
    fun adoptProbeId(session: HttpSession): Boolean {
        if (!hasGrant(session)) return false
        val flow = openFlow() ?: return false
        val discordId = DiscordId.orNull(probeId(session)) ?: return false
        if (!owners.adoptForSetup(discordId)) return false
        complete(flow, session, StoredText.of("stored.setup.adopted", discordId.toString()))
        return true
    }

    /**
     * The setup was done in one browser, the first owner login happens in another (ERR-001). Completing needs a
     * redeemed code (someone read the log or the code file), a configured login provider and an ID from
     * `panel.owners` — never an adopted one, adoption stays in the session with the code. Language and time zone
     * were stored with the code already; the other session's grant ends with the flow.
     */
    private fun completeFromOtherSession(discordId: Long): ProbeResult {
        val flow = openFlow() ?: return ProbeResult.NOT_SETUP
        // Only the first-run setup: during a recovery owners still log in with the old client, which must not end it
        if (flow.purpose != SetupPurpose.SETUP || flow.redeemedAt == null || !registrations.isConfigured()) return ProbeResult.NOT_SETUP
        if (!owners.isOwner(DiscordId.orNull(discordId)) || owners.unset()) return ProbeResult.NOT_SETUP
        complete(flow, null, StoredText.of("stored.setup.other-session", discordId.toString()))
        return ProbeResult.COMPLETED
    }

    private fun complete(flow: SetupCode, session: HttpSession?, message: String) {
        flow.completedAt = now()
        repository.save(flow)
        session?.let { s -> listOf(ATTR_FLOW, ATTR_UNTIL, ATTR_PROBE_ID, PanelLocaleResolver.SETUP_LANGUAGE, SETUP_TIME_ZONE).forEach(s::removeAttribute) }
        deleteQuietly(dataDir().resolve(CODE_FILE))
        audit(flow.purpose, message, actor(flow.purpose))
        log.info("{} completed", if (flow.purpose == SetupPurpose.RECOVERY) "Recovery" else "Setup")
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────────────

    /** Stores one pick at once, but only for a session that holds the code. */
    private fun storeIfGranted(session: HttpSession, store: (HttpSession, String) -> Unit) {
        if (!hasGrant(session)) return
        val flow = openFlow() ?: return
        store(session, actor(flow.purpose))
    }

    /** Takes over what the page showed where the session has no pick of its own and the setting is unset. */
    private fun adoptShown(session: HttpSession, shownLanguage: String?, shownTimeZone: String?) {
        if (session.getAttribute(PanelLocaleResolver.SETUP_LANGUAGE) == null && !settings.isSet(LanguageSettings.DEFAULT_LANGUAGE)) {
            PanelLanguage.fromTag(shownLanguage)?.let { session.setAttribute(PanelLocaleResolver.SETUP_LANGUAGE, it.tag) }
        }
        if (chosenTimeZone(session) == null && !settings.isSet(TimeZoneSettings.TIME_ZONE) && !shownTimeZone.isNullOrBlank()) {
            TimeZoneSettings.TIME_ZONE.parse(shownTimeZone).getOrNull()?.let { session.setAttribute(SETUP_TIME_ZONE, it) }
        }
    }

    /** Unchanged values write nothing ([SettingsService.update]); [complete] needs no second store. */
    private fun storeChoices(session: HttpSession, actor: String) {
        saveChosenLanguage(session, actor)
        saveChosenTimeZone(session, actor)
    }

    /** The language picked in the first step becomes the system language; without a pick the setting stays as it is. */
    private fun saveChosenLanguage(session: HttpSession, actor: String) {
        val tag = PanelLanguage.fromTag(session.getAttribute(PanelLocaleResolver.SETUP_LANGUAGE) as? String)?.tag ?: return
        settings.update(LanguageSettings.DEFAULT_LANGUAGE, tag, actor)
            ?.let { log.warn("System language from the setup not stored: {}", it.key) }
    }

    /** The time zone picked in the first step becomes the system time zone; without a pick the setting stays. */
    private fun saveChosenTimeZone(session: HttpSession, actor: String) {
        val zone = chosenTimeZone(session) ?: return
        settings.update(TimeZoneSettings.TIME_ZONE, zone, actor)
            ?.let { log.warn("System time zone from the setup not stored: {}", it.key) }
    }

    fun dataDir(): Path = Paths.get(environment.getProperty(DATA_DIR_PROPERTY, DEFAULT_DATA_DIR))

    private fun recoveryRequested(): Boolean =
        environment.getProperty(RECOVER_PROPERTY).toBoolean() || Files.exists(dataDir().resolve(RECOVER_FILE))

    private fun closeOpenFlow() {
        openFlow()?.let {
            it.invalidatedAt = now()
            repository.save(it)
        }
        deleteQuietly(dataDir().resolve(CODE_FILE))
    }

    private fun matches(flow: SetupCode, rawCode: String): Boolean =
        MessageDigest.isEqual(hash(normalize(rawCode)).toByteArray(), flow.codeHash.toByteArray())

    private fun writeCodeFile(code: String): Path? = try {
        val dir = Files.createDirectories(dataDir())
        val file = dir.resolve(CODE_FILE)
        Files.deleteIfExists(file)
        try {
            Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } catch (_: UnsupportedOperationException) {
            Files.createFile(file) // not POSIX (Windows): the folder's ACL applies
        } catch (_: FileAlreadyExistsException) {
            // created in between; overwritten below
        }
        Files.writeString(file, code + "\n")
        file.toAbsolutePath()
    } catch (e: Exception) {
        log.warn("Could not write the setup code to {}: {}", dataDir(), e.message)
        null
    }

    private fun deleteQuietly(path: Path) {
        try {
            Files.deleteIfExists(path)
        } catch (e: Exception) {
            log.warn("Could not delete {}: {}", path, e.message)
        }
    }

    private fun audit(purpose: SetupPurpose, message: String, actor: String) {
        auditRepository.save(
            PanelAuditEntry(
                kind = if (purpose == SetupPurpose.RECOVERY) AuditKind.RECOVERY else AuditKind.SETUP,
                subject = purpose.name.lowercase(),
                newValue = message,
                changedAt = now(),
                changedBy = actor,
            )
        )
    }

    private fun actor(purpose: SetupPurpose): String =
        if (purpose == SetupPurpose.RECOVERY) RECOVERY_ACTOR else SETUP_ACTOR

    private fun now(): LocalDateTime = LocalDateTime.now(clock)

    companion object {
        /** Who changed a setting during the first-run setup (a token, shown in the reader's language). */
        val SETUP_ACTOR = StoredText.of("stored.setup.actor")
        /** Who changed a setting during a recovery. */
        val RECOVERY_ACTOR = StoredText.of("stored.recovery.actor")
        const val DATA_DIR_PROPERTY = "panel.data-dir"
        const val DEFAULT_DATA_DIR = "data"
        const val RECOVER_PROPERTY = "panel.recover"
        const val CODE_FILE = "setup-code"
        const val RECOVER_FILE = "recover"
        val CODE_VALIDITY: Duration = Duration.ofHours(24)
        val SESSION_VALIDITY: Duration = Duration.ofMinutes(30)
        val SESSION_EXPIRED = UiMessage("setup.error.session-expired")

        private const val ATTR_FLOW = "panel.setup.flow"
        private const val ATTR_UNTIL = "panel.setup.until"
        private const val ATTR_PROBE_ID = "panel.setup.probe-id"

        /** Session attribute: the system time zone picked in the first step, until [complete] stores it. */
        const val SETUP_TIME_ZONE = "panel.setup.time-zone"
        private const val CODE_BYTES = 16
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        private val random = SecureRandom()

        /** 128 random bits as Base32 in groups of four: `ABCD-EFGH-…` (26 characters). */
        fun generateCode(): String {
            val bytes = ByteArray(CODE_BYTES).also { random.nextBytes(it) }
            return base32(bytes).chunked(4).joinToString("-")
        }

        /** Upper case, without dashes and spaces — so the code may be typed in any grouping. */
        fun normalize(code: String): String = code.uppercase().filter { it in ALPHABET }

        fun hash(code: String): String =
            MessageDigest.getInstance("SHA-256").digest(normalize(code).toByteArray())
                .joinToString("") { "%02x".format(it) }

        private fun base32(bytes: ByteArray): String {
            val out = StringBuilder()
            var buffer = 0
            var bits = 0
            for (b in bytes) {
                buffer = (buffer shl 8) or (b.toInt() and 0xff)
                bits += 8
                while (bits >= 5) {
                    out.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                    bits -= 5
                }
            }
            if (bits > 0) out.append(ALPHABET[(buffer shl (5 - bits)) and 31])
            return out.toString()
        }
    }
}
