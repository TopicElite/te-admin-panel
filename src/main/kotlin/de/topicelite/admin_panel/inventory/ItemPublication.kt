package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.Length
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/**
 * One publication of the items into the game database of a server. [snapshot] is the full list as it went to
 * `te_items` (JSON of [BridgeItem]s); a rollback publishes it again as a new revision.
 */
@Entity
@Table(
    name = "item_publication",
    uniqueConstraints = [UniqueConstraint(name = "uk_item_publication_revision", columnNames = ["server_id", "revision"])],
)
class ItemPublication(
    @Column(name = "server_id", nullable = false)
    var serverId: Long = 0,
    @Column(nullable = false)
    var revision: Int = 0,
    @Column(nullable = false)
    var itemCount: Int = 0,
    @Column(nullable = false)
    var changedCount: Int = 0,
    @Column(nullable = false)
    var removedCount: Int = 0,
    /** Items the database route could not carry, one `name: reason` per line. */
    @Column(length = Length.LONG32)
    var skipped: String? = null,
    @Column(length = Length.LONG32, nullable = false)
    var snapshot: String = "[]",
    @Column(length = 500)
    var comment: String? = null,
    /** Id of the `items.reload` action in `te_bridge_actions`. */
    var actionId: Int? = null,
    /** Revision this publication brought back, `null` for a normal publication. */
    var rollbackOf: Int? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Column(length = 128)
    var createdBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val skippedLines: List<String> get() = skipped?.lines()?.filter { it.isNotBlank() }.orEmpty()
}

interface ItemPublicationRepository : JpaRepository<ItemPublication, Long> {
    fun findTop20ByServerIdOrderByRevisionDesc(serverId: Long): List<ItemPublication>
    fun findFirstByServerIdOrderByRevisionDesc(serverId: Long): ItemPublication?
    fun findByServerIdAndRevision(serverId: Long, revision: Int): ItemPublication?
    fun deleteAllByServerId(serverId: Long)
}
