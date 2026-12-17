package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * A deleted panel definition (item/shop/crafting/garage) whose deletion is not live yet.
 *
 * Deleting removes the row, so nothing would be left to sit in TESTING and unlock "publish". This
 * placeholder therefore runs the same workflow as a change: DRAFT (deleted) → TESTING (regenerated on the
 * test server) → REVIEW (deploy request) → removed after the transfer to live. States only via
 * `PendingRemovalService`.
 */
@Entity
@Table(name = "pending_removals")
data class PendingRemoval(
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var scope: RemovalScope = RemovalScope.ITEM,
    /** Key of the deleted entry (item name, shop key, garageKey, …); display only. */
    var entryKey: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    var removedAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
