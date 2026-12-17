package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.settings.DocsSettings
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/** Result of the last check, kept in memory only. */
data class UpdateCheckResult(
    val repository: String,
    val checkedAt: LocalDateTime,
    val release: LatestRelease? = null,
    val problem: String? = null,
)

/** What the settings tab shows: running version, switch, last result. */
data class UpdateStatus(
    /** As the build says, e.g. `1.2.0` or `0.1.0-SNAPSHOT`. */
    val running: String,
    val enabled: Boolean,
    val result: UpdateCheckResult?,
    val updateAvailable: Boolean,
    /** Built from the sources (`-SNAPSHOT`) or without a readable version: no dashboard notice. */
    val developmentBuild: Boolean,
)

/** The dashboard notice for owners and admins. */
data class UpdateNotice(
    val latest: String,
    val running: String,
    val releaseUrl: String,
    /**
     * Section "Updating" of the installation page: on the documentation website in the reader's language, or
     * `docs/installation.md#updating` in a fork's repository when that fork has no website of its own ([guideUrl]).
     */
    val guideUrl: String,
)

/**
 * Asks GitHub for the latest release (`GitHubReleaseSource`) five minutes after the start and twice a day,
 * keeps the answer in memory and tells owners and admins when it is newer than the running version.
 * Switch and repository: [UpdateCheckSettings]. A failed check is logged once per reason, at info level —
 * no network, a fork without releases or GitHub's rate limit are no faults of the panel.
 *
 * Development builds (`-SNAPSHOT`) are checked too, so the settings tab shows the latest release, but never
 * get the dashboard notice: they are run from the sources and updated with git.
 *
 * Docs: `docs/configuration.md` and `docs/installation.md`.
 */
@Service
@BelongsToModule("panel")
class UpdateCheckService internal constructor(
    private val settings: SettingsService,
    private val source: ReleaseSource,
    runningVersion: String,
    private val clock: Clock,
) {
    @Autowired
    constructor(
        settings: SettingsService,
        source: ReleaseSource,
        @Value("\${spring.application.version:unknown}") runningVersion: String,
    ) : this(settings, source, runningVersion, Clock.systemUTC())

    private val log = LoggerFactory.getLogger(javaClass)

    val running: String = runningVersion.trim()
    private val runningParsed: SemanticVersion? = SemanticVersion.parse(running)
    private val developmentBuild: Boolean = runningParsed == null || runningParsed.isSnapshot

    private val last = AtomicReference<UpdateCheckResult?>(null)
    private var loggedProblem: String? = null
    private var loggedRelease: String? = null

    /** Once, five minutes after the start (a time zone has no meaning here, so no cron). */
    @Scheduled(initialDelay = START_DELAY_MS, fixedDelay = Long.MAX_VALUE)
    fun checkAfterStart() = check()

    @Scheduled(cron = "0 23 4,16 * * *")
    fun checkTwiceADay() = check()

    /** Switching the check on or pointing it at another repository asks GitHub right away, in the background. */
    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key != UpdateCheckSettings.ENABLED.key && event.key != UpdateCheckSettings.REPOSITORY.key) return
        last.set(null)
        Thread.ofVirtual().name("update-check").start { check() }
    }

    /** One lookup, unless switched off. Synchronized so the start, the schedule and a click never overlap. */
    @Synchronized
    fun check() {
        if (!enabled()) {
            last.set(null)
            return
        }
        val repository = settings.get(UpdateCheckSettings.REPOSITORY)
        val now = LocalDateTime.now(clock)
        val result = when (val lookup = source.latest(repository)) {
            is ReleaseLookup.Found -> UpdateCheckResult(repository, now, release = lookup.release)
            is ReleaseLookup.Failed -> UpdateCheckResult(repository, now, release = last.get()?.takeIf { it.repository == repository }?.release, problem = lookup.reason)
        }
        last.set(result)
        logOnce(result)
    }

    /**
     * Check now, from the settings tab. Returns `false` when the last check is younger than a minute —
     * GitHub allows 60 requests an hour without a token, shared by everything on the host's address.
     */
    fun checkNow(): Boolean {
        val previous = last.get()
        if (previous != null && previous.checkedAt.isAfter(LocalDateTime.now(clock).minus(MANUAL_INTERVAL))) return false
        check()
        return true
    }

    fun status(): UpdateStatus {
        val result = last.get()
        return UpdateStatus(running, enabled(), result, isNewer(result?.release), developmentBuild)
    }

    /** The notice for the dashboard: owners and admins of a release build, unless dismissed for this version. */
    fun notice(webUser: WebUser, locale: Locale): UpdateNotice? {
        if (!webUser.administrator || developmentBuild || !enabled()) return null
        val result = last.get() ?: return null
        val release = result.release?.takeIf { isNewer(it) } ?: return null
        if (settings.find(DISMISSED) == release.version.toString()) return null
        return UpdateNotice(
            latest = release.version.toString(),
            running = running,
            releaseUrl = release.url,
            guideUrl = guideUrl(result.repository, locale),
        )
    }

    /**
     * The website (`docs.website-url`, German pages under `de/`) when an operator set one or the releases come from
     * the default repository, whose docs the default website shows. A fork with its own repository but the default
     * website gets the page in its own repository instead: the default website describes the original.
     */
    internal fun guideUrl(repository: String, locale: Locale): String {
        val website = settings.find(DocsSettings.WEBSITE_URL)?.trim().orEmpty()
        val websiteFits = settings.isSet(DocsSettings.WEBSITE_URL) || repository == UpdateCheckSettings.REPOSITORY.default
        if (website.isEmpty() || !websiteFits) return "https://github.com/$repository/blob/main/docs/installation.md#updating"
        val base = if (website.endsWith("/")) website else "$website/"
        val language = if (locale.language == "de") "de/" else ""
        return "${base}${language}installation/#updating"
    }

    /** Hides the notice for [version] for everyone until a newer one appears. Only the version currently offered counts. */
    fun dismiss(version: String, actor: String): Boolean {
        val offered = last.get()?.release?.takeIf { isNewer(it) }?.version?.toString() ?: return false
        if (version != offered) return false
        settings.update(DISMISSED, offered, actor)
        return true
    }

    private fun enabled(): Boolean = settings.get(UpdateCheckSettings.ENABLED)

    private fun isNewer(release: LatestRelease?): Boolean =
        release != null && runningParsed != null && release.version > runningParsed

    private fun logOnce(result: UpdateCheckResult) {
        if (result.problem != null) {
            if (result.problem != loggedProblem) log.info("Update check for {} failed: {}", result.repository, result.problem)
            loggedProblem = result.problem
            return
        }
        loggedProblem = null
        val release = result.release ?: return
        if (isNewer(release) && release.tag != loggedRelease) {
            log.info("Panel version {} is available (running {}): {}", release.version, running, release.url)
            loggedRelease = release.tag
        }
    }

    companion object {
        private const val START_DELAY_MS = 5 * 60_000L
        private val MANUAL_INTERVAL: Duration = Duration.ofMinutes(1)

        /**
         * Version whose notice was dismissed. Stored through [SettingsService] (cache, audit log) but deliberately
         * not in the register: it is no form field. The category has no effect outside the register.
         */
        val DISMISSED = SettingKey(
            key = "update-check.dismissed-version",
            type = SettingType.Text,
            default = null,
            category = SettingCategory.OPERATIONS,
            validate = { if (SemanticVersion.parse(it) != null) null else UiMessage("setting.rule.version") },
        )
    }
}
