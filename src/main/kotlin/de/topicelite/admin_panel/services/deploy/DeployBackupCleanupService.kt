package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.gameserver.files.FileType
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Deletes deploy backups older than the retention, whether the transfer succeeded or not. Layout:
 * `<backup-path>/<requestId>/<timestamp>/…`, one folder per attempt ([DeployTransferService]); the backups of resource
 * updates the same way below `<backup-path>/resource-updates/<updateId>/<timestamp>/…`.
 */
@BelongsToModule("deploy", runsWhenOff = true)
@Service
class DeployBackupCleanupService(private val deployConfig: DeployConfig) {
    private val logger = LoggerFactory.getLogger(DeployBackupCleanupService::class.java)

    @Scheduled(cron = "0 0 4 * * *")
    fun cleanupOldBackups() {
        val root = Path.of(deployConfig.backupPath.ifBlank { return })
        if (!Files.isDirectory(root)) return
        val cutoff = Instant.now().minus(deployConfig.backupRetentionDays, ChronoUnit.DAYS).epochSecond
        val deleted = cleanTree(root, cutoff, skip = RESOURCE_UPDATES) + cleanTree(root.resolve(RESOURCE_UPDATES), cutoff, skip = null)
        if (deleted > 0) logger.info("[Deploy-Backup-Cleanup] removed {} backups older than {} days", deleted, deployConfig.backupRetentionDays)
    }

    /** `<root>/<id>/<attempt>`: attempts older than [cutoff] go, an id folder left empty goes with them. */
    private fun cleanTree(root: Path, cutoff: Long, skip: String?): Int {
        if (!Files.isDirectory(root)) return 0
        val backups = LocalFileAccess(root.toString())
        var deleted = 0
        backups.list().filter { it.type == FileType.DIRECTORY && it.name != skip }.forEach { request ->
            val attempts = backups.list(request.name).filter { it.type == FileType.DIRECTORY }
            attempts.filter { it.modifiedEpochSec < cutoff }.forEach { attempt ->
                backups.delete("${request.name}/${attempt.name}")
                deleted++
            }
            if (backups.list(request.name).isEmpty()) backups.delete(request.name)
        }
        return deleted
    }

    companion object {
        /** Folder of the resource-update backups below the deploy backups (`ResourceUpdateService`). */
        const val RESOURCE_UPDATES = "resource-updates"
    }
}
