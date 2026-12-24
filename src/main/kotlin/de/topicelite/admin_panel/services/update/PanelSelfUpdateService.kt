package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.UpdateCheckSettings
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ExitCodeGenerator
import org.springframework.boot.SpringApplication
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationContext
import org.springframework.context.event.EventListener
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicReference
import javax.sql.DataSource
import kotlin.system.exitProcess

/** What the dashboard shows about a panel update of this instance. */
data class PanelUpdateState(
    /** The start script can switch JARs and the setting is not off. */
    val available: Boolean,
    /** The current owner may click. */
    val mayInstall: Boolean,
    val working: Boolean,
    val problem: UiMessage?,
    /** The start script went back to [rolledBackFrom]'s predecessor by itself after a failed start. */
    val rolledBackFrom: String?,
    val rolledBackReason: String?,
)

/**
 * The panel updates itself when the start script runs it (`PanelLauncher`): it loads and checks the JAR of the
 * release like a resource archive (official repository, `.sha256`, attestation), backs up its database, puts the
 * JAR next to the running one, leaves a `pending` note for the script and ends with exit code 75. The script starts
 * the new JAR; that start removes the note once it is ready ([confirmStart]). A start that breaks before Liquibase
 * changed anything goes back to the old JAR by itself (`LiquibaseFailureRecorder` tells the script), afterwards
 * only with the backup.
 *
 * Owners only. Nothing happens while a deploy, a resource update, an import or a mass unban runs.
 */
@Service
@BelongsToModule("panel")
class PanelSelfUpdateService(
    private val launcher: PanelLauncher,
    private val updateCheck: UpdateCheckService,
    private val artifacts: ReleaseArtifacts,
    private val backup: PanelDatabaseBackup,
    private val settings: SettingsService,
    private val audit: PanelAuditEntryRepository,
    private val context: ApplicationContext,
    dataSource: DataSource,
    @Value("\${spring.application.version:unknown}") runningVersion: String,
) {
    private val logger = LoggerFactory.getLogger(PanelSelfUpdateService::class.java)
    private val jdbc = JdbcTemplate(dataSource)
    private val running: SemanticVersion? = SemanticVersion.parse(runningVersion.trim())
    private val files get() = launcher.files
    private val working = AtomicReference<String?>(null)
    private val problem = AtomicReference<UiMessage?>(null)

    /** Where the work runs, how the panel ends and what counts as busy; tests replace them. */
    internal var background: (() -> Unit) -> Unit = { work -> Thread.ofPlatform().name("panel-update").start(work) }
    internal var busy: () -> String? = { busyWith() }
    internal var exit: () -> Unit = {
        Thread.ofPlatform().name("panel-update-exit").start {
            Thread.sleep(EXIT_DELAY_MS)
            exitProcess(SpringApplication.exit(context, ExitCodeGenerator { EXIT_CODE }))
        }
    }

    fun state(webUser: WebUser): PanelUpdateState {
        val available = enabled()
        val rolledBack = files.read(files.rolledBack)
        return PanelUpdateState(
            available = available,
            mayInstall = available && webUser.panelOwner,
            working = working.get() != null,
            problem = problem.get(),
            rolledBackFrom = rolledBack["target"],
            rolledBackReason = rolledBack["reason"]?.takeIf { it.isNotBlank() },
        )
    }

    private fun enabled(): Boolean = launcher.available() && settings.get(UpdateCheckSettings.PANEL_MODE) != UpdateCheckSettings.PANEL_OFF

    /** Starts the update to [version] in the background; `null` when it started, otherwise why not. */
    fun install(version: String, webUser: WebUser): UiMessage? {
        if (!webUser.panelOwner) return UiMessage("panel-update.error.owner")
        return start(version, AuditActor.of(webUser))
    }

    /** Patch releases in the chosen hour, when the setting asks for it. */
    @Scheduled(cron = "0 17 * * * *")
    fun installPatchOnSchedule() {
        if (!enabled() || settings.get(UpdateCheckSettings.PANEL_MODE) != UpdateCheckSettings.PANEL_PATCH) return
        if (SystemTime.nowLocal().hour != settings.get(UpdateCheckSettings.PANEL_HOUR)) return
        val offered = updateCheck.status().result?.release?.version ?: return
        val current = running ?: return
        if (!isPatchOf(offered, current)) return
        start(offered.toString(), AUTOMATIC)?.let { logger.info("Automatic panel update to {} not started: {}", offered, it.key) }
    }

    @Synchronized
    private fun start(version: String, actor: String): UiMessage? {
        if (!enabled()) return UiMessage("panel-update.error.unavailable")
        if (working.get() != null) return UiMessage("panel-update.error.working")
        val target = SemanticVersion.parse(version)?.takeIf { !it.isPreRelease } ?: return UiMessage("panel-update.error.version")
        val offered = updateCheck.status().result?.release?.version
        // Only the version the official repository announced, so a form value cannot pick an arbitrary or older tag.
        if (offered != target || running == null || target <= running) return UiMessage("panel-update.error.version")
        if (settings.get(UpdateCheckSettings.REPOSITORY) != OfficialRepo.PANEL.slug) return UiMessage("panel-update.error.fork")
        busy()?.let { return UiMessage("panel-update.error.busy", it) }
        working.set(version)
        problem.set(null)
        background {
            try {
                run(target, actor)
            } catch (e: UpdateException) {
                fail(target, e.ui, e.message)
            } catch (e: Exception) {
                fail(target, UiMessage("panel-update.error.failed", e.message ?: e.javaClass.simpleName), e.message)
            }
        }
        return null
    }

    private fun run(target: SemanticVersion, actor: String) {
        val name = "te-admin-panel-$target.jar"
        val previous = launcher.jar ?: error("No running JAR")
        val artifact = artifacts.fetch(OfficialRepo.PANEL, OfficialRepo.PANEL.releaseTag("te-admin-panel", target), name)
        val stamp = SystemTime.nowUtc().format(STAMP)
        val dump = backup.write(files.backups.resolve("panel-$running-$stamp.sql.gz"))
        val changesets = backup.changesets()
        // Checked again just before the switch: a job that started during the download would be cut off by the exit.
        busy()?.let { throw UpdateException("busy: $it", UiMessage("panel-update.error.busy", it)) }
        launcher.install(artifact.path, name)
        files.write(files.pending, linkedMapOf(
            "target" to name,
            "previous" to previous,
            "attempts" to "0",
            "changesets" to changesets.toString(),
            "version" to target.toString(),
            "backup" to dump.file.fileName.toString(),
            "by" to actor,
        ))
        files.delete(files.rolledBack)
        audit.save(PanelAuditEntry(kind = AuditKind.UPDATE, subject = "panel", oldValue = running.toString(), newValue = target.toString(), changedBy = actor))
        logger.info("Panel update to {}: backup {} ({} rows), restarting through the start script", target, dump.file, dump.rows)
        exit()
    }

    private fun fail(target: SemanticVersion, ui: UiMessage, detail: String?) {
        logger.warn("Panel update to {} failed: {}", target, detail)
        problem.set(ui)
        working.set(null)
    }

    /** A job that an exit would cut off, as its kind for the message; `null` when the panel may restart. */
    private fun busyWith(): String? {
        val now = utcNow()
        return when {
            count("SELECT COUNT(*) FROM server_file_lock WHERE expires_at > ?", now) > 0 -> "deploy"
            count("SELECT COUNT(*) FROM resource_update WHERE status IN ('PLANNED', 'DOWNLOADING', 'BACKED_UP')") > 0 -> "resource-update"
            count("SELECT COUNT(*) FROM import_batch WHERE status = 'RUNNING'") > 0 -> "import"
            count("SELECT COUNT(*) FROM ban_mass_revoke WHERE status IN ('RUNNING', 'RETRY_WAIT')") > 0 -> "mass-unban"
            else -> null
        }
    }

    private fun count(sql: String, vararg args: Any): Int = jdbc.queryForObject(sql, Int::class.java, *args) ?: 0

    /** The new JAR is up: the note goes, the way back is kept for `--rollback`, older JARs and backups go. */
    @EventListener(ApplicationReadyEvent::class)
    fun confirmStart() {
        val pending = files.read(files.pending)
        val target = pending["target"] ?: return
        if (target != launcher.jar) return
        files.write(files.last, linkedMapOf("previous" to (pending["previous"] ?: ""), "target" to target, "version" to (pending["version"] ?: "")))
        files.delete(files.pending)
        files.delete(files.failed)
        launcher.prune(setOfNotNull(target, pending["previous"]))
        pruneBackups()
        audit.save(PanelAuditEntry(kind = AuditKind.UPDATE, subject = "panel", newValue = "started $target", changedBy = pending["by"]))
        logger.info("Panel update to {} started", target)
    }

    /** Hides the card about an automatic way back. */
    fun dismissRollback(webUser: WebUser): Boolean {
        if (!webUser.administrator) return false
        files.delete(files.rolledBack)
        return true
    }

    private fun pruneBackups() {
        val dir = files.backups
        if (!Files.isDirectory(dir)) return
        Files.list(dir).use { all ->
            all.filter { it.fileName.toString().endsWith(".sql.gz") }
                .sorted(compareByDescending { Files.getLastModifiedTime(it) })
                .skip(KEEP_BACKUPS.toLong())
                .forEach { runCatching { Files.delete(it) } }
        }
    }

    companion object {
        /** The start script reads it as "start the JAR named in pending". */
        const val EXIT_CODE = 75
        const val AUTOMATIC = "automatic panel update"
        private const val EXIT_DELAY_MS = 1500L
        private const val KEEP_BACKUPS = 3
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** Same major and minor, higher patch: the only kind installed without a click. */
        fun isPatchOf(offered: SemanticVersion, running: SemanticVersion): Boolean =
            !offered.isPreRelease && offered.major == running.major && offered.minor == running.minor && offered > running
    }
}
