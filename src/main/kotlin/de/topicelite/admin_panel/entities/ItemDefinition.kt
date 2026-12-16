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
 * Zentrale Pflegestelle für ein Item. Aus dieser Entity werden generiert:
 *  - ox_inventory/data/items.lua  (Item-Definition + optionaler rawLua-Anteil)
 *  - esx_basicneeds/config.lua    (Konsum-Effekt, nur wenn consumable)
 *  - devcore_needs/configs        (nur wenn devcoreEnabled)
 *  - devcore_smoke/configs        (nur wenn smokeCategory gesetzt)
 *
 * Der `name` ist der gemeinsame Schlüssel in allen Dateien und muss eindeutig sein.
 */
@Entity
@Table(name = "item_definitions")
data class ItemDefinition(
    // ── Kern (→ items.lua) ───────────────────────────────────────────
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

    // ── Raw-Lua (→ items.lua, Recht canEditItemRawLua) ───────────────
    /** Wird roh in die Item-Definition eingefügt (buttons/export/client.usingItem/…). */
    @Column(length = Length.LONG32)
    var rawLua: String? = null,

    /**
     * Wenn true: der Item-Body wird ausschließlich aus `rawLua` erzeugt
     * (`['name'] = { <rawLua> }`), ohne die Standard-Spalten einzumischen.
     * Für Items mit eingebettetem Lua-Code (buttons/action-Funktionen), die sich nicht
     * als Spalten abbilden lassen und deren Body 1:1 erhalten bleiben muss.
     */
    var rawOnly: Boolean = false,

    // ── Konsum (→ esx_basicneeds/config.lua) ─────────────────────────
    var consumable: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var consumeType: ConsumeType? = null,
    /** Wiederherstellungs-Wert (hunger/thirst), esx_basicneeds `status`. */
    var consumeStatus: Int? = null,
    var consumeProp: String? = null,
    var consumeRemove: Boolean = true,
    /** Raw-Override für Anim/pos/rot; leer = Standard-Ess/Trink-Default (~90 % identisch). */
    @Column(length = Length.LONG32)
    var consumeAnimOverride: String? = null,

    // ── devcore_needs (Alkohol/Essen/Trinken, → devcore_needs/configs) ─
    var devcoreEnabled: Boolean = false,
    /** FOOD | DRINK | GLASS */
    var devcoreType: String? = null,
    var devcoreSize: Int? = null,
    var devcoreStatus: Int? = null,
    var devcoreAlcohol: Double? = null,
    var devcoreStress: Int? = null,
    var devcoreBiteMin: Int? = null,
    var devcoreBiteMax: Int? = null,
    /** Prop + Anim (+ AllowedItems etc.) als Lua-Source — der komplexe/visuelle Teil. */
    @Column(length = Length.LONG32)
    var devcorePropAnimLua: String? = null,

    // ── devcore_smoke (Rauchen, → devcore_smoke/configs) ──────────────
    // Leere Felder ersetzt der Generator durch SmokeDefaults — außer Status, Husten und Listen.
    /** Tabelle in devcore_smoke; null = nicht rauchbar. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var smokeCategory: SmokeCategory? = null,
    /** Nur SMOKING_ITEM: NEED_LIGHTER | BONG | VAPE | VAPE-PUFF (Bindestrich ⇒ String statt Enum). */
    var smokeType: String? = null,
    /** Prop.Default (Blättchen: Prop.Paper). */
    var smokeProp: String? = null,
    /** Prop.Light (angezündet, nur NEED_LIGHTER) bzw. Prop.Weed (Blättchen). */
    var smokePropAlt: String? = null,
    /** Setting.Size — Länge, Füllmenge bzw. Züge, je nach Art. */
    var smokeSize: Double? = null,
    /** Setting.Remove / Setting.Time — Abbrand je Intervall (nur NEED_LIGHTER). */
    var smokeBurnAmount: Double? = null,
    var smokeBurnSeconds: Int? = null,
    /** AfterExhale.ExhaleTime min/max (Sekunden). */
    var smokeExhaleMin: Int? = null,
    var smokeExhaleMax: Int? = null,
    /** AfterExhale.RemoveAfterExhale — Verbrauch je Zug. */
    var smokeExhaleAmount: Double? = null,
    /** AfterExhale.ExhaleEffect: enable / intensity / effect (Animpostfx, null = false). */
    var smokeScreenEffect: Boolean = false,
    var smokeScreenIntensity: Int? = null,
    var smokeScreenFx: String? = null,
    var smokeShakeCam: Boolean = false,
    /** AfterExhale.CoughChance — 1 zu N; null = nie (false). */
    var smokeCoughChance: Int? = null,
    /** AfterExhale.Status — null = keine Wirkung. */
    var smokeStress: Int? = null,
    var smokeArmor: Int? = null,
    var smokeHigh: Int? = null,
    /** AllowedItems (BONG/VAPE): Zeilen `item|anzeigename`. */
    @Column(length = Length.LONG32)
    var smokeAllowedItems: String? = null,
    /** Quantity — Zigaretten je Schachtel bzw. Blättchen je Packung. */
    var smokeQuantity: Int? = null,
    /** CigarettePack.ItemInPack. */
    var smokeItemInPack: String? = null,
    /** Lighters.Remove_Durability min/max (nur ox_inventory). */
    var smokeDurabilityMin: Int? = null,
    var smokeDurabilityMax: Int? = null,
    /** RollingPapers.RollingItems: Zeilen `knospe|joint`. */
    @Column(length = Length.LONG32)
    var smokeRollingItems: String? = null,
    /** Positions / Particles / Anims als Lua — leer = Vorlage aus SmokeDefaults. */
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
