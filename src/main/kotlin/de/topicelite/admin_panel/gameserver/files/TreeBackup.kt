package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.gameserver.transfer.TransferStrategies
import de.topicelite.admin_panel.gameserver.transfer.TransferStrategy
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.SystemTime
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Whether a backup folder still exists and until when the retention keeps it. */
data class BackupStatus(val available: Boolean, val expiresAt: LocalDateTime?)

/**
 * Backup of paths below a [FileAccess] into a folder on the panel host, and the way back. Shared by deploy transfers
 * and resource updates, so both restore the same way. Every line goes through `emit` as a [StoredText] token
 * (`js.deploy.log.*`), the logs show it in the reader's language.
 */
class TreeBackup(private val strategies: TransferStrategies) {

    /**
     * Saves every path the target has into [backupDir]. A path new on the target leaves the nearest folder above it
     * that the target already has, empty, so a [rollback] knows which folders to remove again.
     */
    fun backup(target: FileAccess, paths: List<String>, backupDir: Path, emit: (String) -> Unit): FileAccess {
        Files.createDirectories(backupDir)
        val backup = LocalFileAccess(backupDir.toString())
        val toBackup = strategies.between(target, backup)
        paths.forEach { path ->
            if (target.isPresent(path)) {
                toBackup.copyTree(path)
                emit("[Backup] " + line("js.deploy.log.backup-saved", path))
            } else {
                rememberParent(target, backupDir, path)
                emit("[Backup] " + line("js.deploy.log.backup-nothing", path))
            }
        }
        return backup
    }

    /** Puts back every path that has a backup, right after a failed attempt. Paths that are new on the target stay. */
    fun restore(target: FileAccess, backup: FileAccess, paths: List<String>, emit: (String) -> Unit) {
        val fromBackup = runCatching { strategies.between(backup, target) }.getOrElse {
            emit("ERROR: ${it.message} - " + line("js.deploy.log.restore-none"))
            return
        }
        paths.filter(backup::isPresent).forEach { path ->
            try {
                target.delete(path)
                fromBackup.copyTree(path)
                adoptPermissions(target, path, emit)
                emit("[Rollback] " + line("js.deploy.log.restored", path))
            } catch (e: Exception) {
                emit("ERROR: " + line("js.deploy.log.restore-failed", path, e.message))
            }
        }
    }

    /**
     * The way back, days later: every path is deleted on the target first and then copied from [backupDir]; a path
     * without backup was new and stays deleted, with the folders it brought. Throws on the first failure.
     */
    fun rollback(target: FileAccess, backupDir: String, paths: List<String>, emit: (String) -> Unit) {
        val backup = LocalFileAccess(backupDir)
        val fromBackup = strategies.between(backup, target)
        paths.forEach { path -> rollbackPath(target, backup, fromBackup, path, emit) }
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

    /** A failed chmod is no reason to undo anything: the files are there, they may only be too strict. */
    fun adoptPermissions(target: FileAccess, path: String, emit: (String) -> Unit) {
        try {
            target.adoptPermissions(path)
        } catch (e: FileAccessException) {
            emit("WARNING: " + line("js.deploy.log.permissions", path, e.message))
        }
    }

    private fun rememberParent(target: FileAccess, backupDir: Path, path: String) {
        val existing = parentsOf(path).firstOrNull(target::isPresent) ?: return
        Files.createDirectories(backupDir.resolve(existing))
    }

    /** Stops at the first folder that holds anything or that the target had before (see [rememberParent]). */
    private fun removeNewFolders(target: FileAccess, backup: FileAccess, path: String, emit: (String) -> Unit) {
        for (folder in parentsOf(path)) {
            if (backup.isPresent(folder) || !target.isPresent(folder) || target.list(folder).isNotEmpty()) return
            target.delete(folder)
            emit("[Rollback] " + line("js.deploy.log.rollback-folder-removed", folder))
        }
    }

    /** Folders above [path], nearest first, without the root. */
    private fun parentsOf(path: String): List<String> =
        generateSequence(RelativePath.parse(path).parent) { it.parent }.map { it.toString() }.takeWhile { it.isNotEmpty() }.toList()

    private fun line(key: String, vararg args: Any?): String = StoredText.of(key, *args)

    companion object {
        /** A backup counts as long as its folder exists; the cleanup removes it [retentionDays] after its last change. */
        fun status(dir: String?, retentionDays: Long): BackupStatus {
            val path = dir?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: return BackupStatus(false, null)
            if (!Files.isDirectory(path)) return BackupStatus(false, null)
            val expiresAt = SystemTime.fromInstant(Files.getLastModifiedTime(path).toInstant().plus(retentionDays, ChronoUnit.DAYS))
            return BackupStatus(true, expiresAt)
        }
    }
}
