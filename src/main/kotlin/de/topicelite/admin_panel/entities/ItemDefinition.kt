package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.SmokeCategory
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
 * Single source for an item. Generated from this entity:
 *  - ox_inventory/data/items.lua  (item definition + optional rawLua part)
 *  - esx_basicneeds/config.lua    (consume effect, only if consumable)
 *  - devcore_needs/configs        (only if devcoreEnabled)
 *  - devcore_smoke/configs        (only if smokeCategory is set)
 *
 * `name` is the shared key in all files and must be unique.
 */
@Entity
@Table(name = "item_definitions")
data class ItemDefinition(
    // ── Core (→ items.lua) ───────────────────────────────────────────
    @Column(nullable = false, unique = true)
    var name: String = "",
    @Column(nullable = false)
    var label: String = "",
    var weight: Int = 0,
    var stackable: Boolean = true,
    var closeOnUse: Boolean = true,
    @Column(length = Length.LONG32)
    var description: String? = null,
    var degradeMinutes: Int? = null,
    var image: String? = null,

    // ── Raw Lua (→ items.lua, right canEditItemRawLua) ───────────────
    /** Inserted raw into the item definition (buttons/export/client.usingItem/…). */
    @Column(length = Length.LONG32)
    var rawLua: String? = null,

    /**
     * If true, the item body is built from `rawLua` only (`['name'] = { <rawLua> }`) without the standard
     * columns. For items with embedded Lua code (buttons/action functions) that cannot be mapped to
     * columns and whose body must stay 1:1.
     */
    var rawOnly: Boolean = false,

    // ── Consume (→ esx_basicneeds/config.lua) ────────────────────────
    var consumable: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var consumeType: ConsumeType? = null,
    /** Restore value (hunger/thirst), esx_basicneeds `status`. */
    var consumeStatus: Int? = null,
    var consumeProp: String? = null,
    var consumeRemove: Boolean = true,
    /** Raw override for anim/pos/rot; empty = standard eat/drink default. */
    @Column(length = Length.LONG32)
    var consumeAnimOverride: String? = null,

    // ── devcore_needs (alcohol/food/drink, → devcore_needs/configs) ─
    var devcoreEnabled: Boolean = false,
    /** FOOD | DRINK | GLASS */
    var devcoreType: String? = null,
    var devcoreSize: Int? = null,
    var devcoreStatus: Int? = null,
    var devcoreAlcohol: Double? = null,
    var devcoreStress: Int? = null,
    var devcoreBiteMin: Int? = null,
    var devcoreBiteMax: Int? = null,
    /** Prop + anim (+ AllowedItems etc.) as Lua source, the complex visual part. */
    @Column(length = Length.LONG32)
    var devcorePropAnimLua: String? = null,

    // ── devcore_smoke (smoking, → devcore_smoke/configs) ──────────────
    // The generator fills empty fields from SmokeDefaults, except status, cough and lists.
    /** Table in devcore_smoke; null = not smokable. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var smokeCategory: SmokeCategory? = null,
    /** SMOKING_ITEM only: NEED_LIGHTER | BONG | VAPE | VAPE-PUFF (hyphen ⇒ String instead of enum). */
    var smokeType: String? = null,
    /** Prop.Default (rolling papers: Prop.Paper). */
    var smokeProp: String? = null,
    /** Prop.Light (lit, NEED_LIGHTER only) or Prop.Weed (rolling papers). */
    var smokePropAlt: String? = null,
    /** Setting.Size: length, fill amount or puffs, depending on the kind. */
    var smokeSize: Double? = null,
    /** Setting.Remove / Setting.Time: burn per interval (NEED_LIGHTER only). */
    var smokeBurnAmount: Double? = null,
    var smokeBurnSeconds: Int? = null,
    /** AfterExhale.ExhaleTime min/max (seconds). */
    var smokeExhaleMin: Int? = null,
    var smokeExhaleMax: Int? = null,
    /** AfterExhale.RemoveAfterExhale: consumption per puff. */
    var smokeExhaleAmount: Double? = null,
    /** AfterExhale.ExhaleEffect: enable / intensity / effect (Animpostfx, null = false). */
    var smokeScreenEffect: Boolean = false,
    var smokeScreenIntensity: Int? = null,
    var smokeScreenFx: String? = null,
    var smokeShakeCam: Boolean = false,
    /** AfterExhale.CoughChance: 1 in N; null = never (false). */
    var smokeCoughChance: Int? = null,
    /** AfterExhale.Status; null = no effect. */
    var smokeStress: Int? = null,
    var smokeArmor: Int? = null,
    var smokeHigh: Int? = null,
    /** AllowedItems (BONG/VAPE): lines `item|display name`. */
    @Column(length = Length.LONG32)
    var smokeAllowedItems: String? = null,
    /** Quantity: cigarettes per pack or papers per packet. */
    var smokeQuantity: Int? = null,
    /** CigarettePack.ItemInPack. */
    var smokeItemInPack: String? = null,
    /** Lighters.Remove_Durability min/max (ox_inventory only). */
    var smokeDurabilityMin: Int? = null,
    var smokeDurabilityMax: Int? = null,
    /** RollingPapers.RollingItems: lines `bud|joint`. */
    @Column(length = Length.LONG32)
    var smokeRollingItems: String? = null,
    /** Positions / Particles / Anims as Lua; empty = template from SmokeDefaults. */
    @Column(length = Length.LONG32)
    var smokeLua: String? = null,

    // ── Workflow / Audit ─────────────────────────────────────────────
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var publishState: PublishState = PublishState.DRAFT,
    /** Handed to a deploy request at least once; until then a request with only such items is "New". */
    var publishedOnce: Boolean = false,
    @ManyToOne
    var createdBy: WebUser? = null,
    @ManyToOne
    var updatedBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    var updatedAt: LocalDateTime = utcNow(),

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)
