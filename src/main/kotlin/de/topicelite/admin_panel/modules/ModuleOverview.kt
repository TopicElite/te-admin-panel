package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/** One line of the module table: switch state and why it cannot be switched right now. */
data class ModuleRow(
    val module: PanelModule,
    val enabled: Boolean,
    val blockReason: UiMessage?,
    /** Modules this one needs, for their names (`labelKey`). */
    val requires: List<PanelModule>,
    val permissionCount: Int,
    val updatedAt: LocalDateTime?,
    val updatedBy: String?,
)

data class ModuleColumn(val group: ModuleGroup, val rows: List<ModuleRow>)

/** The module table of Settings → Module and of the setup guide, grouped like [ModuleGroup]. */
@Component
class ModuleOverview(private val moduleService: ModuleService) {

    fun columns(): List<ModuleColumn> = ModuleGroup.entries.map { group ->
        ModuleColumn(group, ModuleRegistry.modules.filter { it.group == group }.map(::row))
    }

    private fun row(module: PanelModule): ModuleRow {
        val state = moduleService.state(module.key)
        return ModuleRow(
            module = module,
            enabled = moduleService.isEnabled(module),
            blockReason = moduleService.blockReason(module),
            requires = module.requires.mapNotNull { ModuleRegistry.find(it) },
            permissionCount = module.permissions.size,
            updatedAt = state?.updatedAt,
            updatedBy = state?.updatedBy,
        )
    }
}
