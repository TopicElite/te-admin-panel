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
 * ox_inventory Kauf-Shop (data/shops.lua, `return { Key = {...} }`).
 * Vollständig strukturiert: alle Felder statt Lua. `rawLua` nur noch Notausgang für
 * exotische Zusatz-Keys (i. d. R. leer).
 * Delimited-TEXT-Felder (vom Zeilen-Editor gepflegt):
 *  - groupsText:    Zeilen `job|grade`
 *  - locationsText: Zeilen `x|y|z`
 *  - targetsText:   Zeilen `x|y|z|length|width|heading|minZ|maxZ|distance`
 *  - modelText:     Zeilen `propname`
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
    /** Notausgang für exotische Zusatz-Keys, i. d. R. leer. */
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
 * Eine Zeile im `inventory = { … }` eines Shops.
 *
 * `grade` und `metadata` sind eigene Felder statt Roh-Lua, weil beides in den Original-Configs
 * flächendeckend vorkommt (Waffenschränke: Rang-Staffelung, Waffen: `registered`/`serial`).
 * [metadataText] hält die freien Zusatzfelder als `key=value`, mit `;` getrennt
 * (`registered=true; serial=PD`) — die Werte-Typen (bool/Zahl/String) leitet der Generator ab.
 * ⚠️ `|` darf in keinem Feld stehen: das Textarea des Zeilen-Editors trennt damit die Spalten.
 */
@Entity
@Table(name = "shop_items")
data class ShopItem(
    @ManyToOne
    var shop: ShopDefinition = ShopDefinition(),
    var itemName: String = "",
    var price: Int = 0,
    /** ox `grade` — Mindest-Jobrang für diese Zeile. NULL = für alle sichtbar. */
    var grade: Int? = null,
    /** ox `metadata` — freie Zusatzfelder, `key=value` mit `;` getrennt. */
    @Column(length = Length.LONG32)
    var metadataText: String? = null,
    /** Notausgang für exotische Zusatz-Keys je Zeile (Roh-Lua), i. d. R. leer. */
    @Column(length = Length.LONG32)
    var extraLua: String? = null,
    var sortOrder: Int = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
