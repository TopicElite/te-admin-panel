package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.PublishState
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Sell shop (config of the sell script, `Config.Shops = { {...} }`), fully structured. `coordsText` =
 * `x|y|z`. Blip as single fields.
 */
@Entity
@Table(name = "sell_shops")
data class SellShop(
    @Column(nullable = false, unique = true)
    var sellKey: String = "",
    var label: String = "",
    var ped: String? = null,
    /** `x|y|z`. */
    var coordsText: String? = null,
    var heading: Double? = null,
    var scenario: String? = null,
    var useBlip: Boolean = false,
    var currency: String? = null,
    var blipSprite: Int? = null,
    var blipColor: Int? = null,
    var blipScale: Double? = null,
    var blipName: String? = null,
    /** Escape hatch, usually empty. */
    @Column(length = Length.LONG32)
    var rawLua: String? = null,
    var sortOrder: Int = 0,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    var createdAt: LocalDateTime = utcNow(),
    var updatedAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

@Entity
@Table(name = "sell_items")
data class SellItem(
    @ManyToOne
    var sellShop: SellShop = SellShop(),
    var itemName: String = "",
    var price: Int = 0,
    var sortOrder: Int = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
