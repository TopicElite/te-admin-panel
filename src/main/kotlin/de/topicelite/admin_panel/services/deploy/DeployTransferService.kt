package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.FileMissingException
import de.topicelite.admin_panel.gameserver.files.FileType
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.gameserver.transfer.TransferProgress
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategies
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class FileEntry(val name: String, val directory: Boolean, val path: String)
data class BrowseResult(val currentPath: String, val entries: List<FileEntry>)

enum class TransferOutcome { SUCCESS, FAILED }

/** [log] goes to `deploy_request.transfer_log` ([TransferLogCollector]); [targetLocation] pins the rollback. */
data class TransferResult(val outcome: TransferOutcome, val backupDir: String, val log: String = "", val targetLocation: String? = null)
/** [log] goes to `deploy_request.rollback_log`, success or not: which paths came back, which were removed. */
data class RollbackResult(val outcome: TransferOutcome, val log: String)
data class BackupStatus(val available: Boolean, val expiresAt: LocalDateTime?)

/** Stops a transfer or rollback; the message goes to the progress log. */
/** [message] is a [StoredText] token: the log shows it in the reader's language. */
private class DeployAbort(message: String) : RuntimeException(message)

/**
 * Token of a log line (`js.deploy.log.*`): the stored log and the live view show it in the reader's language.
 * Arguments are plain text; a text that may hold a token (an exception message) stands next to it instead.
 */
private fun line(key: String, vararg args: Any?): String = StoredText.of(key, *args)

/**
 * Carries out deploy requests between any two servers: backup of the target on the panel host, copy or
 * delete per path, restore on failure, rollback later. Files only through `FileAccess`, copies only
 * through a `TransferStrategy`, so it does not matter which server is local and which is reached over SSH.
 */
@Service
class DeployTransferService(
    private val deployConfig: DeployConfig,
    private val files: GameServerFiles,
    private val strategies: TransferStrategies,
) {
    private val logger = LoggerFactory.getLogger(DeployTransferService::class.java)
    private val backupTimestampFormatter = DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss")

    private companion object {
        const val FULL_PERCENT = 100
    }

    private class Job(
        val request: DeployRequest,
        val paths: List<String>,
        val target: FileAccess,
        val toTarget: TransferStrategy?,
        val targetLocation: String,
    )

    fun browse(server: GameServer, relativePath: String): BrowseResult {
        val children = try {
            resources(server).list(relativePath)
        } catch (_: FileMissingException) {
            emptyList()
        }
        val entries = children.map { FileEntry(it.name, it.type == FileType.DIRECTORY, childPath(relativePath, it.name)) }
            .sortedWith(compareBy({ !it.directory }, { it.name.lowercase() }))
        return BrowseResult(relativePath, entries)
    }

    /**
     * Paths **missing** on [server], for requests over an API token, which have no file browser. Check
     * [DeployPaths.problem] first. Throws on connection problems and [SecurityException] for a symlink out of `resources/`.
     */
    fun missingOn(server: GameServer, filePaths: String): List<String> {
        val check = resources(server).check(DeployPaths.split(filePaths))
        if (check.outside.isNotEmpty()) {
            throw SecurityException("Path leads out of resources/ through a symlink: ${check.outside.joinToString(", ")}")
        }
        return check.missing
    }

    private fun childPath(parent: String, name: String): String = if (parent.isBlank()) name else "${parent.trimEnd('/')}/$name"

    /**
     * Backup → copy or delete → restore on failure. Backups are always kept, each attempt in its own folder
     * `<backup-path>/<id>/<timestamp>` (system time zone, as the log shows it); [DeployBackupCleanupService]
     * removes them after the retention.
     * [percentEmit] gets `"percent|speed|path/count"`, only when the percentage changes.
     */
    fun transferAll(request: DeployRequest, progressEmit: (String) -> Unit, percentEmit: (String) -> Unit = {}): TransferResult {
        val backupDir = Path.of(deployConfig.backupPath, request.id.toString(), SystemTime.nowLocal().format(backupTimestampFormatter))
        val log = TransferLogCollector()
        val emit: (String) -> Unit = { line ->
            log.add(line)
            progressEmit(line)
        }
        fun failed() = TransferResult(TransferOutcome.FAILED, backupDir.toString(), log.render())

        val job = try {
            prepare(request)
        } catch (e: Exception) {
            // The reason may be a token itself (DeployAbort): it goes before the token, never into it
            emit("ERROR: ${e.message} - " + line("js.deploy.log.aborted"))
            return failed()
        }
        val backup = try {
            backUp(job, backupDir, emit)
        } catch (e: Exception) {
            logger.error("Deploy transfer #{}: backup failed: {}", request.id, e.message)
            emit("ERROR: " + line("js.deploy.log.backup-failed", e.message, request.targetServerName))
            return failed()
        }
        try {
            carryOut(job, emit, percentEmit)
        } catch (e: Exception) {
            logger.error("Deploy transfer #{} failed: {}", request.id, e.message)
            emit("ERROR: ${e.message}")
            restore(job, backup, emit)
            emit(retentionNote(backupDir))
            return failed()
        }
        percentEmit("$FULL_PERCENT||${job.paths.size}/${job.paths.size}")
        emit("TRANSFER_DONE")
        emit(retentionNote(backupDir))
        return TransferResult(TransferOutcome.SUCCESS, backupDir.toString(), log.render(), job.targetLocation)
    }

    /** Everything is resolved and checked before anything is touched, the source paths included. */
    private fun prepare(request: DeployRequest): Job {
        DeployPaths.problem(request.filePaths)?.let { throw DeployAbort(it) }
        val paths = DeployPaths.split(request.filePaths)
        val targetServer = targetServerOf(request)
        val target = resources(targetServer)
        paths.forEach(target::locate)
        if (request.transferMode == DeployTransferMode.DELETE_ONLY) {
            return Job(request, paths, target, null, files.location(targetServer, ServerRoot.RESOURCES))
        }
        val sourceServer = request.sourceServer ?: throw DeployAbort(line("js.deploy.log.source-gone", request.sourceServerName))
        val source = resources(sourceServer)
        // Same folder on both sides first: its reason beats any path problem, which would only follow from it
        val toTarget = strategies.between(source, target)
        val check = source.check(paths)
        if (check.outside.isNotEmpty()) throw DeployAbort(line("js.deploy.log.symlink-outside", sourceServer.name, check.outside.joinToString(", ")))
        if (check.missing.isNotEmpty()) throw DeployAbort(line("js.deploy.log.missing-on-source", sourceServer.name, check.missing.joinToString(", ")))
        return Job(request, paths, target, toTarget, files.location(targetServer, ServerRoot.RESOURCES))
    }

    private fun backUp(job: Job, backupDir: Path, emit: (String) -> Unit): FileAccess {
        Files.createDirectories(backupDir)
        val backup = LocalFileAccess(backupDir.toString())
        val toBackup = strategies.between(job.target, backup)
        job.paths.forEach { path ->
            // Only report a backup that exists: a path new on the target has nothing to save (P-003).
            if (job.target.isPresent(path)) {
                toBackup.copyTree(path)
                emit("[Backup] " + line("js.deploy.log.backup-saved", path))
            } else {
                rememberParent(job.target, backupDir, path)
                emit("[Backup] " + line("js.deploy.log.backup-nothing", path))
            }
        }
        return backup
    }

    /**
     * A path new on the target may bring new folders with it (`[new]/res`). The nearest folder above it that the
     * target already has is created empty in the backup, so a rollback knows which folders to remove again.
     */
    private fun rememberParent(target: FileAccess, backupDir: Path, path: String) {
        val existing = parentsOf(path).firstOrNull(target::isPresent) ?: return
        Files.createDirectories(backupDir.resolve(existing))
    }

    /** Folders above [path], nearest first, without the root. */
    private fun parentsOf(path: String): List<String> =
        generateSequence(RelativePath.parse(path).parent) { it.parent }.map { it.toString() }.takeWhile { it.isNotEmpty() }.toList()

    private fun carryOut(job: Job, emit: (String) -> Unit, percentEmit: (String) -> Unit) {
        val overallPercent = OverallPercent(job.paths.size, percentEmit)
        job.paths.forEachIndexed { index, path ->
            if (!clearTarget(job, path, emit)) return@forEachIndexed
            job.toTarget!!.copyTree(path, object : TransferProgress {
                override fun line(text: String) {
                    SshOutputLog.log(logger, "Deploy-Transfer #${job.request.id} '$path'", text)
                    emit(text)
                }

                override fun percent(percent: Int, speed: String) = overallPercent.update(index, percent, speed)
            })
            adoptPermissions(job.target, path, emit)
        }
    }

    /** Deletes what the mode asks for; `false` when nothing is to be copied afterwards. */
    private fun clearTarget(job: Job, path: String, emit: (String) -> Unit): Boolean {
        val present = job.target.isPresent(path)
        when (job.request.transferMode) {
            DeployTransferMode.DELETE_ONLY -> {
                if (present) {
                    job.target.delete(path)
                    emit("[Delete] " + line("js.deploy.log.delete-only", path))
                } else {
                    emit("[Delete] " + line("js.deploy.log.delete-skipped", path))
                }
                return false
            }
            DeployTransferMode.DELETE_AND_REUPLOAD -> if (present) {
                job.target.delete(path)
                emit("[Delete] " + line("js.deploy.log.deleted", path))
            }
            DeployTransferMode.COPY -> Unit
        }
        return true
    }

    /** Progress over all paths as `"percent|speed|path/count"`, emitted only when the percentage changes. */
    private class OverallPercent(private val count: Int, private val emit: (String) -> Unit) {
        private var last = -1

        fun update(index: Int, percent: Int, speed: String) {
            val overall = (index * FULL_PERCENT + percent) / count
            if (overall == last) return
            last = overall
            emit("$overall|$speed|${index + 1}/$count")
        }
    }

    /** Puts back every path that has a backup. Paths that are new on the target stay. */
    private fun restore(job: Job, backup: FileAccess, emit: (String) -> Unit) {
        val fromBackup = runCatching { strategies.between(backup, job.target) }.getOrElse {
            emit("ERROR: ${it.message} - " + line("js.deploy.log.restore-none"))
            return
        }
        job.paths.filter(backup::isPresent).forEach { path ->
            try {
                job.target.delete(path)
                fromBackup.copyTree(path)
                adoptPermissions(job.target, path, emit)
                emit("[Rollback] " + line("js.deploy.log.restored", path))
            } catch (e: Exception) {
                emit("ERROR: " + line("js.deploy.log.restore-failed", path, e.message))
            }
        }
    }

    /** A failed chmod is no reason to undo a transfer: the files are there, they may only be too strict. */
    private fun adoptPermissions(target: FileAccess, path: String, emit: (String) -> Unit) {
        try {
            target.adoptPermissions(path)
        } catch (e: FileAccessException) {
            emit("WARNING: " + line("js.deploy.log.permissions", path, e.message))
        }
    }

    /**
     * Rollback of a transferred request, days later, from [DeployRequest.lastBackupDir]. Every path is deleted
     * on the target first and then copied from the backup; a path without backup was new and stays deleted.
     * Refused when the target server points to another place than at the time of the backup.
     */
    fun rollback(request: DeployRequest, progressEmit: (String) -> Unit): RollbackResult {
        val log = TransferLogCollector()
        val emit: (String) -> Unit = { line ->
            log.add(line)
            progressEmit(line)
        }
        try {
            val job = prepareRollback(request)
            val backup = LocalFileAccess(request.lastBackupDir!!)
            val fromBackup = strategies.between(backup, job.target)
            job.paths.forEach { path -> rollbackPath(job.target, backup, fromBackup, path, emit) }
        } catch (e: Exception) {
            logger.error("Rollback #{} failed: {}", request.id, e.message)
            emit("ERROR: ${e.message} - " + line("js.deploy.log.rollback-aborted"))
            return RollbackResult(TransferOutcome.FAILED, log.render())
        }
        emit("ROLLBACK_DONE")
        return RollbackResult(TransferOutcome.SUCCESS, log.render())
    }

    private fun rollbackPath(target: FileAccess, backup: FileAccess, fromBackup: TransferStrategy, path: String, emit: (String) -> Unit) {
        target.delete(path)
        if (!backup.isPresent(path)) {
            emit("[Rollback] " + line("js.deploy.log.rollback-removed", path))
            removeNewFolders(target, backup, path, emit)
            return
        }
        fromBackup.copyTree(path)
        adoptPermissions(target, path, emit)
        emit("[Rollback] " + line("js.deploy.log.restored", path))
    }

    /**
     * Folders above a removed path that the transfer created: empty now and not in the backup (see
     * [rememberParent]). Stops at the first folder that holds anything or that the target had before.
     */
    private fun removeNewFolders(target: FileAccess, backup: FileAccess, path: String, emit: (String) -> Unit) {
        for (folder in parentsOf(path)) {
            if (backup.isPresent(folder) || !target.isPresent(folder) || target.list(folder).isNotEmpty()) return
            target.delete(folder)
            emit("[Rollback] " + line("js.deploy.log.rollback-folder-removed", folder))
        }
    }

    private fun prepareRollback(request: DeployRequest): Job {
        DeployPaths.problem(request.filePaths)?.let { throw DeployAbort(it) }
        val backupDir = request.lastBackupDir
        if (backupDir.isNullOrBlank() || !Files.isDirectory(Path.of(backupDir))) {
            throw DeployAbort(line("js.deploy.log.no-backup", deployConfig.backupRetentionDays))
        }
        val targetServer = targetServerOf(request)
        val location = files.location(targetServer, ServerRoot.RESOURCES)
        if (request.lastBackupLocation != location) {
            throw DeployAbort(line("js.deploy.log.location-changed", targetServer.name, request.lastBackupLocation))
        }
        val target = resources(targetServer)
        val paths = DeployPaths.split(request.filePaths)
        paths.forEach(target::locate)
        return Job(request, paths, target, null, location)
    }

    /** Whether the request still has a backup and until when the retention keeps it. */
    fun backupStatus(request: DeployRequest): BackupStatus {
        val dir = request.lastBackupDir?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: return BackupStatus(false, null)
        if (!Files.isDirectory(dir)) return BackupStatus(false, null)
        val expiresAt = SystemTime.fromInstant(
            Files.getLastModifiedTime(dir).toInstant().plus(deployConfig.backupRetentionDays, ChronoUnit.DAYS),
        )
        return BackupStatus(true, expiresAt)
    }

    private fun resources(server: GameServer): FileAccess = files.open(server, ServerRoot.RESOURCES)

    private fun targetServerOf(request: DeployRequest): GameServer =
        request.targetServer ?: throw DeployAbort(line("js.deploy.log.target-gone", request.targetServerName))

    private fun retentionNote(backupDir: Path) = line("js.deploy.log.retention", backupDir, deployConfig.backupRetentionDays)
}
