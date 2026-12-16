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
 * `<backup-path>/<requestId>/<timestamp>/…`, one folder per attempt ([DeployTransferService]).
 */
@BelongsToModule("deploy", runsWhenOff = true)
@Service
class DeployBackupCleanupService(private val deployConfig: DeployConfig) {
    private val logger = LoggerFactory.getLogger(DeployBackupCleanupService::class.java)

    @Scheduled(cron = "0 0 4 * * *")
    fun cleanupOldBackups() {
        val root = Path.of(deployConfig.backupPath.ifBlank { return })
        if (!Files.isDirectory(root)) return
        val backups = LocalFileAccess(root.toString())
        val cutoff = Instant.now().minus(deployConfig.backupRetentionDays, ChronoUnit.DAYS).epochSecond

        var deleted = 0
        backups.list().filter { it.type == FileType.DIRECTORY }.forEach { request ->
            val attempts = backups.list(request.name).filter { it.type == FileType.DIRECTORY }
            attempts.filter { it.modifiedEpochSec < cutoff }.forEach { attempt ->
                backups.delete("${request.name}/${attempt.name}")
                deleted++
            }
            if (backups.list(request.name).isEmpty()) backups.delete(request.name)
        }
        if (deleted > 0) logger.info("[Deploy-Backup-Cleanup] removed {} backups older than {} days", deleted, deployConfig.backupRetentionDays)
    }
}
