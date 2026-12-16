package de.topicelite.admin_panel.onboarding.steps

import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.onboarding.SetupGuideStep
import de.topicelite.admin_panel.onboarding.StepStatus
import org.springframework.stereotype.Component
import org.springframework.ui.Model

/**
 * The FiveM servers (file access, txAdmin, game database, bridge) and their jobs for the panel
 * ([ServerRole]). Game data comes from the game database and bridge of the main server
 * ([GameServer.primaryServer]). Each server has its own "Test connection"; the result comes back as a
 * flash attribute and is not stored, so it is no part of the state.
 */
@Component
class GameServerStep(
    private val servers: GameServerService,
    private val roles: GameServerRoles,
) : SetupGuideStep {

    /** [effective] = who does the job now, assigned or automatically; [ambiguous] = several candidates, none chosen. */
    data class RoleRow(val role: ServerRole, val assigned: GameServer?, val effective: GameServer?, val ambiguous: Boolean)

    override val key = "servers"
    override val order = 60
    override val docsLink = GuideDocs.link(key)
    override val fragment = "settings/guide-steps :: servers"

    override fun status(): StepStatus {
        val all = servers.all()
        if (all.isEmpty()) return StepStatus.open(UiMessage("guide.step.servers.status.none"))
        val unconfirmed = all.filter(::needsHostKey)
        if (unconfirmed.isNotEmpty()) {
            return StepStatus.problem(UiMessage("guide.step.servers.status.host-key", unconfirmed.map { it.name }))
        }
        val primary = all.firstOrNull { it.primaryServer }
        if (primary != null && primary.databaseHost.isNullOrBlank()) {
            return StepStatus.open(UiMessage("guide.step.servers.status.no-database", primary.name))
        }
        val rows = roleRows(all)
        val ambiguous = rows.filter { it.ambiguous }
        if (ambiguous.isNotEmpty()) {
            return StepStatus.open(
                StepStatus.join(ambiguous.map {
                    UiMessage("guide.step.servers.status.ambiguous", UiMessage(it.role.labelKey), UiMessage(it.role.usualKind.pluralKey))
                })
            )
        }
        val jobs = rows.map {
            UiMessage("guide.step.servers.status.job", UiMessage(it.role.labelKey), it.effective?.name ?: UiMessage("guide.step.servers.status.nobody"))
        }
        return StepStatus.done(UiMessage("guide.step.servers.status.done", all.size, jobs))
    }

    override fun addTo(model: Model) {
        val all = servers.all()
        model.addAttribute("servers", all)
        model.addAttribute("serverRoles", roleRows(all))
    }

    private fun roleRows(all: List<GameServer>): List<RoleRow> = ServerRole.entries.map { role ->
        val effective = roles.server(role)
        val candidates = all.count { it.kind == role.usualKind }
        RoleRow(role, roles.assigned(role), effective, ambiguous = effective == null && candidates > 1)
    }

    private fun needsHostKey(server: GameServer): Boolean = server.fileAccess == FileAccessType.SSH && server.sshHostKeys.isNullOrBlank()
}
