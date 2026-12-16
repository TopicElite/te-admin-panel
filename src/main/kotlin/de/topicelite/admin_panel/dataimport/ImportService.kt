package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.UserRepository
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.Executors

/**
 * Preview, run and undo of an import (`docs/import.md`). The run is a background job on one
 * thread (`data-import`), one transaction per record: a broken record is logged and skipped, the rest
 * goes on. Progress is written to the batch every [PROGRESS_EVERY] records; the page reloads to show it.
 *
 * A restart of the panel ends a running batch as [ImportBatchStatus.FAILED]; starting the same data again
 * skips what is already there.
 */
@Service
class ImportService(
    private val staging: ImportStaging,
    private val lookup: ImportLookup,
    private val writer: ImportWriter,
    private val undoer: ImportUndo,
    private val batches: ImportBatchRepository,
    private val entries: ImportEntryRepository,
    private val txAdminAdmins: TxAdminAdminRepository,
    private val users: UserRepository,
    private val systemTexts: SystemTexts,
    transactionManager: PlatformTransactionManager,
) {
    private val logger = LoggerFactory.getLogger(ImportService::class.java)
    private val tx = TransactionTemplate(transactionManager)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "data-import").apply { isDaemon = true } }

    class ImportException(ui: UiMessage) : ImportProblem(ui)

    @PreDestroy
    fun shutdown() { worker.shutdownNow() }

    @EventListener(ApplicationReadyEvent::class)
    fun failInterrupted() {
        tx.executeWithoutResult { _ ->
            batches.findByStatusIn(listOf(ImportBatchStatus.RUNNING)).forEach {
                it.status = ImportBatchStatus.FAILED
                it.finishedAt = utcNow()
                it.appendLog(StoredText.of("import.log.restarted"))
            }
        }
    }

    // ── preview ─────────────────────────────────────────────────────────────────────────────

    fun preview(token: String, options: ImportOptions): ImportPreview {
        val staged = staging.meta(token)
        val records = staging.records(token)
        val now = utcNow()
        return ImportPlanner(lookup.identityIndex(), lookup.knownEntries(staged.source), now).preview(records, options)
    }

    /** Record kinds present in the staged data, for the option checkboxes. */
    fun kindsOf(token: String): List<ImportKind> = staging.records(token).map { it.kind }.distinct().sortedBy { it.ordinal }

    // ── run ─────────────────────────────────────────────────────────────────────────────────

    /** Starts the run in the background and returns the batch id. The staged data is deleted then. */
    fun start(token: String, options: ImportOptions, by: User): Long {
        if (options.kinds.isEmpty()) throw ImportException(UiMessage("import.error.no-kind"))
        if (running() != null) throw ImportException(UiMessage("import.error.already-running"))
        val staged = staging.meta(token)
        val records = staging.records(token)
        val admins = staging.admins(token)
        val issuerId = issuerOf(options, by)
        val batchId = tx.execute { _ ->
            if (admins.isNotEmpty()) storeAdmins(admins)
            batches.save(ImportBatch(
                source = staged.source, label = staged.label.take(255), options = options.describe(),
                total = records.size, createdBy = users.getReferenceById(by.id!!),
            )).id!!
        }
        staging.delete(token)
        logger.info("Import #{} ({}, {} entries) started by {}", batchId, staged.source, records.size, by.username)
        worker.execute { process(batchId, staged.source, options, issuerId, records) }
        return batchId
    }

    private fun issuerOf(options: ImportOptions, by: User): Long =
        options.issuerDiscordId?.let { users.findByDiscordIdLong(it).orElse(null)?.id } ?: by.id!!

    /** `admins.json` read with this import: txAdmin authors (also of live events) resolve through it. */
    private fun storeAdmins(admins: List<TxAdminFiles.AdminAccount>) {
        val now = utcNow()
        admins.forEach { txAdminAdmins.save(TxAdminAdmin(it.name.take(64), it.discordId, now)) }
    }

    private fun process(batchId: Long, source: ImportSource, options: ImportOptions, issuerId: Long, records: List<ImportRecord>) {
        var run = newRun(batchId, source, options, issuerId)
        val counts = mutableMapOf<RecordOutcome, Int>()
        var failed = 0
        try {
            records.forEachIndexed { i, record ->
                try {
                    val outcome = tx.execute { _ -> writer.write(run, record) }
                    counts.merge(outcome, 1, Int::plus)
                } catch (e: Exception) {
                    failed++
                    run.messages += StoredText.of(record.kind.labelKey) + " " +
                        StoredText.of("import.log.failed", record.externalId, e.message?.lineSequence()?.firstOrNull() ?: e.javaClass.simpleName)
                    logger.warn("Import #{}: entry {} failed", batchId, record.externalId, e)
                    // The index may hold a user of the rolled-back transaction.
                    run = run.let { old -> newRun(batchId, source, options, issuerId).also { it.messages += old.messages; it.unmatchedLogged = old.unmatchedLogged } }
                }
                if ((i + 1) % PROGRESS_EVERY == 0) saveProgress(batchId, i + 1, counts, failed, run)
            }
            finish(batchId, records.size, counts, failed, run, ImportBatchStatus.DONE)
        } catch (e: Exception) {
            logger.error("Import #{} aborted", batchId, e)
            run.messages += StoredText.of("import.log.aborted", e.message)
            finish(batchId, counts.values.sum() + failed, counts, failed, run, ImportBatchStatus.FAILED)
        }
    }

    private fun newRun(batchId: Long, source: ImportSource, options: ImportOptions, issuerId: Long) =
        ImportRun(batchId, source, options, issuerId, lookup.identityIndex(), lookup.knownEntries(source), utcNow(), systemTexts::get)

    private fun saveProgress(batchId: Long, processed: Int, counts: Map<RecordOutcome, Int>, failed: Int, run: ImportRun) {
        tx.executeWithoutResult { _ ->
            val batch = batches.findById(batchId).orElse(null) ?: return@executeWithoutResult
            applyCounts(batch, processed, counts, failed, run)
        }
    }

    private fun finish(batchId: Long, processed: Int, counts: Map<RecordOutcome, Int>, failed: Int, run: ImportRun, status: ImportBatchStatus) {
        tx.executeWithoutResult { _ ->
            val batch = batches.findById(batchId).orElse(null) ?: return@executeWithoutResult
            applyCounts(batch, processed, counts, failed, run)
            // The counters once more as the last line: the log then says how the run ended, even without problems
            batch.appendLog(StoredText.of("import.log.finished", batch.createdCount, batch.duplicateCount, batch.unmatchedCount, batch.filteredCount, batch.failedCount))
            batch.status = status
            batch.finishedAt = utcNow()
        }
        logger.info("Import #{} finished: {}", batchId, counts)
    }

    private fun applyCounts(batch: ImportBatch, processed: Int, counts: Map<RecordOutcome, Int>, failed: Int, run: ImportRun) {
        batch.processed = processed
        batch.createdCount = counts[RecordOutcome.NEW] ?: 0
        batch.duplicateCount = counts[RecordOutcome.EXISTING] ?: 0
        // No column of its own: an invalid Discord ID is a kind of "not assignable" (each one is in the batch log)
        batch.unmatchedCount = (counts[RecordOutcome.UNMATCHED] ?: 0) + (counts[RecordOutcome.INVALID] ?: 0) + (counts[RecordOutcome.CONFLICT] ?: 0)
        batch.filteredCount = counts[RecordOutcome.FILTERED] ?: 0
        batch.failedCount = failed
        run.messages.forEach { batch.appendLog(it) }
        run.messages.clear()
    }

    fun running(): ImportBatch? = tx.execute { _ -> batches.findByStatusIn(listOf(ImportBatchStatus.RUNNING)).firstOrNull() }

    // ── undo ────────────────────────────────────────────────────────────────────────────────

    /**
     * Deletes everything the batch created, newest first (sanctions before the players they hang on),
     * each row in its own transaction. Rows in use since stay and are named in the protocol.
     * [confirmCount] = the number of ledger rows, typed by hand (checked here, not only in the browser).
     * @return how many rows were deleted.
     */
    fun undo(batchId: Long, by: User, confirmCount: String?): Int {
        val batch = tx.execute { _ -> batches.findById(batchId).orElse(null) } ?: throw ImportException(UiMessage("import.error.not-found"))
        if (!batch.status.finished || batch.status == ImportBatchStatus.UNDONE) throw ImportException(UiMessage("import.error.cannot-undo"))
        val ledger = tx.execute { _ -> entries.findByBatchIdOrderByIdDesc(batchId) }.orEmpty().sortedBy { UNDO_ORDER.indexOf(it.kind) }
        if (confirmCount?.trim() != ledger.size.toString()) throw ImportException(UiMessage("import.error.confirm-count", ledger.size.toString()))
        val kept = mutableListOf<String>()
        val deleted = mutableListOf<Long>()
        ledger.forEach { entry ->
            val step = try {
                tx.execute { _ -> undoer.undo(entry) }
            } catch (e: Exception) {
                ImportUndo.UndoStep(StoredText.of("import.log.kept.in-use", entry.kind.name, entry.entityId, e.javaClass.simpleName))
            }
            if (step.kept == null) deleted += entry.id!! else kept += step.kept
        }
        tx.executeWithoutResult { _ ->
            if (deleted.isNotEmpty()) deleted.chunked(500).forEach { entries.deleteByIds(it) }
            val fresh = batches.findById(batchId).orElseThrow()
            fresh.status = ImportBatchStatus.UNDONE
            fresh.undoneAt = utcNow()
            fresh.undoneBy = users.getReferenceById(by.id!!)
            fresh.appendLog(StoredText.of("import.log.undone", by.username, deleted.size, kept.size))
            kept.take(MAX_KEPT_LINES).forEach { fresh.appendLog(it) }
        }
        logger.info("Import #{} undone by {}: {} deleted, {} kept", batchId, by.username, deleted.size, kept.size)
        return deleted.size
    }

    // ── pages ───────────────────────────────────────────────────────────────────────────────

    fun recent(): List<ImportBatch> = tx.execute { _ -> batches.findTop30ByOrderByIdDesc().onEach { it.createdBy?.username } }.orEmpty()

    fun batch(id: Long): ImportBatch? = tx.execute { _ ->
        batches.findById(id).orElse(null)?.also { it.createdBy?.username; it.undoneBy?.username }
    }

    /** Ledger rows of a batch per kind, for the detail page. */
    fun entryCounts(batchId: Long): Map<ImportEntityKind, Long> = tx.execute { _ ->
        entries.countByKind(batchId).associate { (it[0] as ImportEntityKind) to (it[1] as Long) }
    }.orEmpty()

    companion object {
        const val PROGRESS_EVERY = 50
        private const val MAX_KEPT_LINES = 100
        private val UNDO_ORDER = listOf(
            ImportEntityKind.DISCORD_SANCTION, ImportEntityKind.NOTE, ImportEntityKind.WARN, ImportEntityKind.TEMP_BAN,
            ImportEntityKind.BAN, ImportEntityKind.IDENTIFIER, ImportEntityKind.FIVEM_USER, ImportEntityKind.USER,
        )
    }
}
