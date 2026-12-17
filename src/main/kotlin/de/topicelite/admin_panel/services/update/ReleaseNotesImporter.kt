package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.entities.ChangelogReleaseImport
import de.topicelite.admin_panel.enums.ChangelogCategory
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.repositories.ChangelogReleaseImportRepository
import de.topicelite.admin_panel.repositories.ChangelogRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * Fills the panel changelog (`/changelog`) from the release notes that ship with the panel ([ReleaseNoteSource]),
 * once at every start. The existing "new changes" popup then shows the new entries to every web user.
 *
 * Rules:
 * - Only versions up to the running one count (SemVer, as in the update check: `1.1.0-rc.1` gets the notes of
 *   `1.0.x`, not those of `1.1.0`). Development builds (`-SNAPSHOT` or no readable version) import nothing: built
 *   from the sources, their version number does not say which release they contain.
 * - First start with this feature (no row in `changelog_release_import`): only the newest of these versions gets
 *   an entry, all older ones are recorded as handled. A new installation therefore lists one entry instead of the
 *   whole history; that history is on the release page anyway. Its first users get no popup for it: a new account
 *   starts behind the newest existing entry (`WebUserService`).
 * - Later starts: one entry per version not yet handled, oldest first, so the newest has the highest id and comes
 *   first in the popup. After skipping versions in an update each skipped version gets its entry.
 * - A handled version is never imported again, also after its entry was deleted: deleting is the operator's
 *   decision, a restart must not undo it.
 * - Text in the system language (`general.language`) at import time, English when there is no translation.
 *   Changing the language later does not rewrite existing entries; they are ordinary entries and can be edited.
 *
 * Entries written by the operators are not touched.
 */
@Service
@BelongsToModule("panel")
class ReleaseNotesImporter(
    private val source: ReleaseNoteSource,
    private val changelogs: ChangelogRepository,
    private val imports: ChangelogReleaseImportRepository,
    private val systemTexts: SystemTexts,
    transactionManager: PlatformTransactionManager,
    @Value("\${spring.application.version:unknown}") runningVersion: String,
) {
    private val transaction = TransactionTemplate(transactionManager)
    private val log = LoggerFactory.getLogger(javaClass)
    private val running: SemanticVersion? = SemanticVersion.parse(runningVersion)

    @EventListener(ApplicationReadyEvent::class)
    fun onReady() {
        try {
            transaction.executeWithoutResult { importNotes() }
        } catch (e: Exception) {
            // Two instances on one database may race for the same version: the second one loses the insert and
            // rolls back, the first one has written the entry. Nothing to repair, the next start is a no-op.
            log.warn("Release notes were not added to the changelog: {}", e.message)
        }
    }

    /** Returns the versions that got a new changelog entry. Runs in the caller's transaction. */
    fun importNotes(): List<String> {
        val running = running?.takeIf { !it.isSnapshot } ?: return emptyList()
        val notes = source.all().filter { it.version <= running }
        val versions = notes.map { it.version }.distinct().sorted()
        if (versions.isEmpty()) return emptyList()

        val firstStart = imports.count() == 0L
        val handled = imports.findAll().map { it.releaseVersion }.toSet()
        val open = versions.filter { it.toString() !in handled }
        if (open.isEmpty()) return emptyList()
        val withEntry = if (firstStart) listOf(versions.last()) else open

        imports.saveAll(open.map { ChangelogReleaseImport(releaseVersion = it.toString()) })
        val language = systemTexts.language()
        val created = withEntry.mapNotNull { version ->
            val note = notes.firstOrNull { it.version == version && it.language == language }
                ?: notes.firstOrNull { it.version == version && it.language == PanelLanguage.ENGLISH }
                ?: return@mapNotNull null
            changelogs.save(
                Changelog(
                    title = note.title,
                    category = ChangelogCategory.PANEL,
                    version = version.toString(),
                    body = note.body,
                ),
            )
            version.toString()
        }
        if (created.isNotEmpty()) log.info("Added the release notes of {} to the changelog", created.joinToString())
        return created
    }
}
