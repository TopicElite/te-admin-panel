package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.settings.OperationsSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Backups of deploy transfers, always on the panel host below the data folder. Source and target name the
 * deploy request itself. The retention is a setting (tab "Operations").
 */
@Component
class DeployConfig(
    private val dataDir: PanelDataDir,
    private val settings: SettingsService,
) {
    val backupPath: String get() = dataDir.deployBackups.toString()

    val backupRetentionDays: Long get() = settings.get(OperationsSettings.DEPLOY_BACKUP_RETENTION_DAYS).toLong()
}
