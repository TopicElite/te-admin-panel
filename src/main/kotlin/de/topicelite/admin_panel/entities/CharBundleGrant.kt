package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.BundleDelivery
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * A bundle (`te_bundle`) given from the web panel, a refund to a character. Feeds the "given bundles" list
 * on the character detail page.
 *
 * A row is created **only after successful delivery** (online via `te_staff`, offline directly into
 * `users.inventory`). Rejected attempts are only in the log.
 *
 * [bundleId] is the same ID as in the item metadata and in the Loki log (`ic_admin_bundle`), which links a
 * withdrawal in game to this grant.
 *
 * [charName], [itemsJson] and [itemsSummary] are a **snapshot**: label and name may change later, the entry
 * shows what was given back then.
 */
@Entity
@Table(indexes = [Index(columnList = "identifier")])
data class CharBundleGrant(
    var bundleId: String = "",
    /** ESX identifier of the character (`char{n}:{hash}`). */
    var identifier: String = "",
    var charName: String = "",
    /** `[{name, count, label}]`: content of the bundle. */
    @Column(length = Length.LONG32)
    var itemsJson: String = "[]",
    /** Display-ready: `2x water, 1x bread`. */
    @Column(length = Length.LONG32)
    var itemsSummary: String = "",
    @Column(length = Length.LONG32)
    var reason: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var delivery: BundleDelivery = BundleDelivery.ONLINE,
    /** Occupied inventory slot; `null` online if ox_inventory does not report it. */
    var slot: Int? = null,
    /** Who gave it: **`User`, not `WebUser`**, like the other action histories. */
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CharBundleGrant) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "CharBundleGrant(id=$id, bundleId=$bundleId, identifier=$identifier)"
}
