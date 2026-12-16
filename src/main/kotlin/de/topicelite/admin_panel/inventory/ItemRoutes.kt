package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerDeletionListener
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** How the items of a server reach its inventory (docs/items.md). */
enum class ItemRouteKind(override val labelKey: String, val descriptionKey: String) : Translatable {
    FILE("inventory.db.route.file", "inventory.db.route.file.description"),
    DATABASE("inventory.db.route.database", "inventory.db.route.database.description"),
}

@Entity
@Table(name = "item_route")
class ItemRoute(
    @Id
    @Column(name = "server_id")
    var serverId: Long = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var route: ItemRouteKind = ItemRouteKind.FILE,
    var updatedAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var updatedBy: String? = null,
)

interface ItemRouteRepository : JpaRepository<ItemRoute, Long>

/** Route per server; no row = [ItemRouteKind.FILE], the behaviour before the database route existed. */
@Service
class ItemRoutes(
    private val repository: ItemRouteRepository,
    private val auditRepository: PanelAuditEntryRepository,
) {
    fun of(server: GameServer): ItemRouteKind =
        server.id?.let { repository.findById(it).orElse(null)?.route } ?: ItemRouteKind.FILE

    fun usesDatabase(server: GameServer?): Boolean = server != null && of(server) == ItemRouteKind.DATABASE

    @Transactional
    fun set(server: GameServer, route: ItemRouteKind, actor: String) {
        val before = of(server)
        if (before == route) return
        repository.save(ItemRoute(server.id!!, route, utcNow(), actor))
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.SERVER,
                subject = "items-route:${server.key}",
                oldValue = before.name,
                newValue = route.name,
                changedBy = actor,
            )
        )
    }
}

/** The route row of a deleted server (the foreign key cascades too; Hibernate should know). */
@Component
class ItemRouteCleanup(
    private val routes: ItemRouteRepository,
    private val publications: ItemPublicationRepository,
) : GameServerDeletionListener {
    @Transactional
    override fun beforeDelete(server: GameServer) {
        val id = server.id ?: return
        if (routes.existsById(id)) routes.deleteById(id)
        publications.deleteAllByServerId(id)
    }
}
