package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * A job one server does for the panel. Unassigned, the only server of [usualKind] takes it, so that a
 * setup with one test and one live server needs no choice at all. Texts: `server.role.<name>` and `….description`.
 */
enum class ServerRole(val usualKind: GameServerKind) : Translatable {
    /** Generated files (items, shops, garages, economy) go here; default source of new deploy requests. */
    WORKSHOP(GameServerKind.TEST),

    /** Preselected target of new deploy requests; only a transfer here counts as published. */
    DEPLOY_TARGET(GameServerKind.LIVE),
    ;

    override val labelKey: String get() = "server.role." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"
}

@Entity
@Table(name = "game_server_role")
class GameServerRoleAssignment(
    @Id
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    var role: ServerRole = ServerRole.WORKSHOP,
    @ManyToOne(optional = false)
    @JoinColumn(name = "server_id")
    var server: GameServer = GameServer(),
)

interface GameServerRoleRepository : JpaRepository<GameServerRoleAssignment, ServerRole>

/**
 * Removes the roles of a server before it is deleted. The foreign key cascades as well, but a role loaded in
 * the same persistence context would otherwise still point to the deleted server when Hibernate flushes.
 */
@Component
class GameServerRoleCleanup(private val repository: GameServerRoleRepository) : GameServerDeletionListener {
    override fun beforeDelete(server: GameServer) {
        repository.deleteAll(repository.findAll().filter { it.server.id == server.id })
        repository.flush()
    }
}

/** Who does which [ServerRole]. Every change is in `panel_audit_log`. */
@Service
class GameServerRoles(
    private val repository: GameServerRoleRepository,
    private val servers: GameServerService,
    auditRepository: PanelAuditEntryRepository,
) {
    private val audit = GameServerAuditTrail(auditRepository)

    /** The assigned server, otherwise the only one of the usual kind. */
    fun server(role: ServerRole): GameServer? =
        assigned(role) ?: servers.all().filter { it.kind == role.usualKind }.singleOrNull()

    fun assigned(role: ServerRole): GameServer? = repository.findById(role).orElse(null)?.server

    /**
     * Name of the server doing [role] (enum name, e.g. `WORKSHOP`), for buttons and hints in templates:
     * `${@gameServerRoles.serverName('WORKSHOP')}`. `null` without such a server; the template then shows the role label.
     */
    fun serverName(role: String): String? = ServerRole.entries.firstOrNull { it.name == role }?.let { server(it)?.name }

    /** [key] `null` = back to the automatic choice; an unknown key changes nothing. */
    @Transactional
    fun assign(role: ServerRole, key: ServerKey?, actor: String) {
        val before = assigned(role)
        val server = key?.let { servers.find(it) ?: return }
        if (server?.id == before?.id) return
        if (server == null) repository.deleteById(role) else repository.save(GameServerRoleAssignment(role, server))
        audit.roleChanged(role, before, server, actor)
    }
}
