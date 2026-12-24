package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** How a config block reaches the resource on a server. */
enum class ConfigRouteKind(override val labelKey: String, val descriptionKey: String) : Translatable {
    /** The module writes a file as before ("Generate on the workshop server", deploy request). */
    FILE("config.route.file", "config.route.file.description"),
    /** The config channel: revisions in the game database, live without a restart. */
    DATABASE("config.route.database", "config.route.database.description"),
}

@Entity
@Table(
    name = "config_route",
    uniqueConstraints = [UniqueConstraint(name = "uk_config_route_block", columnNames = ["server_id", "block_key"])],
)
class ConfigRoute(
    @Column(name = "server_id", nullable = false)
    var serverId: Long = 0,
    @Column(name = "block_key", nullable = false, length = 130)
    var blockKey: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var route: ConfigRouteKind = ConfigRouteKind.FILE,
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

interface ConfigRouteRepository : JpaRepository<ConfigRoute, Long> {
    fun findByServerIdAndBlockKey(serverId: Long, blockKey: String): ConfigRoute?
    fun deleteAllByServerId(serverId: Long)
}

/**
 * Route per server and block. No row = [ConfigRouteKind.FILE] for a block that has a file route (the behaviour
 * before the channel existed), [ConfigRouteKind.DATABASE] for one that has none.
 */
@Service
class ConfigRoutes(
    private val repository: ConfigRouteRepository,
    private val auditRepository: PanelAuditEntryRepository,
) {
    fun of(server: GameServer, block: ConfigBlock): ConfigRouteKind {
        if (!block.supportsFile) return ConfigRouteKind.DATABASE
        return server.id?.let { repository.findByServerIdAndBlockKey(it, block.key)?.route } ?: ConfigRouteKind.FILE
    }

    fun usesDatabase(server: GameServer?, block: ConfigBlock): Boolean = server != null && of(server, block) == ConfigRouteKind.DATABASE

    /** → false when the block has no file route and [route] is FILE. */
    @Transactional
    fun set(server: GameServer, block: ConfigBlock, route: ConfigRouteKind, actor: String): Boolean {
        if (!block.supportsFile && route == ConfigRouteKind.FILE) return false
        val before = of(server, block)
        if (before == route) return true
        val row = repository.findByServerIdAndBlockKey(server.id!!, block.key) ?: ConfigRoute(server.id!!, block.key)
        row.route = route
        row.updatedAt = utcNow()
        row.updatedBy = actor.take(128)
        repository.save(row)
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.SERVER,
                subject = "config-route:${server.key}:${block.key}".take(128),
                oldValue = before.name,
                newValue = route.name,
                changedBy = actor,
            )
        )
        return true
    }
}

/** Routes and history of a deleted server (the foreign keys cascade too; Hibernate should know). */
@Component
class ConfigChannelCleanup(
    private val routes: ConfigRouteRepository,
    private val publications: ConfigPublicationRepository,
) : GameServerDeletionListener {
    @Transactional
    override fun beforeDelete(server: GameServer) {
        val id = server.id ?: return
        routes.deleteAllByServerId(id)
        publications.deleteAllByServerId(id)
    }
}
