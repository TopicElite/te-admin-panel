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
 * ox_inventory buy shop (data/shops.lua, `return { Key = {...} }`), fully structured. `rawLua` is only an
 * escape hatch for exotic extra keys (usually empty).
 * Delimited TEXT fields (maintained by the row editor):
 *  - groupsText:    lines `job|grade`
 *  - locationsText: lines `x|y|z`
 *  - targetsText:   lines `x|y|z|length|width|heading|minZ|maxZ|distance`
 *  - modelText:     lines `propname`
 */
@Entity
@Table(name = "shop_definitions")
data class ShopDefinition(
    @Column(nullable = false, unique = true)
    var shopKey: String = "",
    /** ox `name`. */
    var label: String = "",
    var blipId: Int? = null,
    var blipColour: Int? = null,
    var blipScale: Double? = null,
    @Column(length = Length.LONG32)
    var groupsText: String? = null,
    @Column(length = Length.LONG32)
    var locationsText: String? = null,
    @Column(length = Length.LONG32)
    var targetsText: String? = null,
    @Column(length = Length.LONG32)
    var modelText: String? = null,
    /** Escape hatch for exotic extra keys, usually empty. */
    @Column(length = Length.LONG32)
    var rawLua: String? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    var createdAt: LocalDateTime = utcNow(),
    var updatedAt: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

/**
 * One row in a shop's `inventory = { … }`.
 *
 * `grade` and `metadata` are own fields instead of raw Lua because both are common in real configs
 * (weapon lockers: rank tiers, weapons: `registered`/`serial`). [metadataText] holds free extra fields as
 * `key=value` separated by `;` (`registered=true; serial=PD`); the generator infers the value types.
 * ⚠️ `|` must not appear in any field: the row editor's textarea uses it as column separator.
 */
@Entity
@Table(name = "shop_items")
data class ShopItem(
    @ManyToOne
    var shop: ShopDefinition = ShopDefinition(),
    var itemName: String = "",
    var price: Int = 0,
    /** ox `grade`: minimum job rank for this row. NULL = visible to everyone. */
    var grade: Int? = null,
    /** ox `metadata`: free extra fields, `key=value` separated by `;`. */
    @Column(length = Length.LONG32)
    var metadataText: String? = null,
    /** Escape hatch for exotic extra keys per row (raw Lua), usually empty. */
    @Column(length = Length.LONG32)
    var extraLua: String? = null,
    var sortOrder: Int = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
