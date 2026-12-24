package de.topicelite.admin_panel.scriptmodules.garages

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.PublishState
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * One garage of `te_garage/config/garages.lua` (`Config.Garages[<key>]`).
 *
 * ⚠️ **[garageKey] is the `garage_id` in `owned_vehicles`**, not just a sort name. Renaming it makes
 * every vehicle parked there unreachable, because it then sits in a garage that no longer exists. That is
 * why the config keys are snake_case and decoupled from the label.
 *
 * Delimited text fields (maintained by the row editor, same pattern as `ShopDefinition`):
 *  - [coordsText]:  one line `x|y|z`: blip/marker location
 *  - [spawnText]:   lines `x|y|z|heading`: spawn points
 *  - [jobsText]:    lines `job|minGrade`: only for [kind] = JOB
 *  - [previewText]: one line `x|y|z|heading`: separate spot for the vehicle preview
 *  - [gateText]:    one line `x|y|z|heading`: gate of the walk-in hall, only for [kind] = PUBLIC/JOB
 *
 * Numbers are kept as **text** and written out unchanged. The original config mixes `315` and `315.0081`;
 * going through `Double` would invent or drop decimals on every generation and make the diff unreadable.
 */
@Entity
@Table(name = "garage_definitions")
data class GarageDefinition(
    /** `garage_id` in `owned_vehicles`. Renaming orphans parked vehicles. */
    @Column(nullable = false, unique = true)
    var garageKey: String = "",
    /** Display name in the game (`label`). */
    var label: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var vehicleType: GarageVehicleType = GarageVehicleType.CAR,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var kind: GarageKind = GarageKind.PUBLIC,
    /** `x|y|z` or `x|y|z|npcHeading`; the fourth value is written as `pedHeading`. */
    @Column(length = Length.LONG32)
    var coordsText: String? = null,
    @Column(length = Length.LONG32)
    var spawnText: String? = null,
    /**
     * Only written for [kind] = JOB. Kept when the kind changes (same as `Faction.routes`), so an
     * accidental kind change does not lose the job assignment.
     */
    @Column(length = Length.LONG32)
    var jobsText: String? = null,
    var blipSprite: Int? = null,
    var blipColor: Int? = null,
    /** Empty = `Config.BlipScale` from `config/config.lua` applies (the usual case). */
    var blipScale: Double? = null,
    @Column(length = Length.LONG32)
    var previewText: String? = null,
    /**
     * Walk-in interior (`hall`, key from `GarageHall.luaValue`), empty = no hall. Only written for
     * [kind] = PUBLIC or JOB; kept on a change to IMPOUND like [jobsText]. Text instead of an enum
     * column so a new hall type needs no constraint.
     */
    var hallKey: String? = null,
    /** Gate point `x|y|z|heading` (`gate`) where vehicles drive into the hall from outside. Only written for PUBLIC/JOB. */
    @Column(length = Length.LONG32)
    var gateText: String? = null,
    /** Escape hatch for unusual extra keys, usually empty. */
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
