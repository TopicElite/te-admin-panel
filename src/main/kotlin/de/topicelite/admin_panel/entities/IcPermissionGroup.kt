package de.topicelite.admin_panel.entities

import jakarta.persistence.CollectionTable
import jakarta.persistence.ElementCollection
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

@Entity
@Table(name = "ic_permission_groups")
data class IcPermissionGroup(
    @Column(nullable = false)
    var name: String = "",

    @Column(nullable = false)
    var color: String = "#818cf8",

    /** Members of this group must be on duty to perform IC actions */
    var dutyRequired: Boolean = false,

    // ── Player actions ──────────────────────────────────────────────
    var canRevive: Boolean = false,
    var canHeal: Boolean = false,
    var canFreeze: Boolean = false,
    var canGoto: Boolean = false,
    var canBring: Boolean = false,
    var canSpectate: Boolean = false,
    var canKill: Boolean = false,

    /** Quick menu → teleport: waypoint / coordinates / back (copying depends on `canCopyvector`) */
    var canTeleport: Boolean = false,
    /** Quick menu → player IDs: name tags above heads */
    var canPlayerids: Boolean = false,

    // ── Sanctions ───────────────────────────────────────────────────
    var canKick: Boolean = false,
    var canWarn: Boolean = false,
    var canBan: Boolean = false,
    var canAnnouncement: Boolean = false,

    // ── Player mode ─────────────────────────────────────────────────
    var canNoclip: Boolean = false,
    var canGodmode: Boolean = false,
    var canInvisible: Boolean = false,
    var canSuperjump: Boolean = false,

    // ── Extended player actions ─────────────────────────────────────
    var canSendpm: Boolean = false,
    var canMarkplayer: Boolean = false,
    var canClothing: Boolean = false,
    var canOpeninventory: Boolean = false,
    var canClearinventory: Boolean = false,
    var canGiveitem: Boolean = false,
    var canDeleteitem: Boolean = false,
    var canChangemoney: Boolean = false,
    var canChangejob: Boolean = false,
    var canGiveped: Boolean = false,
    var canGivevehicle: Boolean = false,
    var canGivevehicledb: Boolean = false,
    var canDeletevehicle: Boolean = false,
    var canRepairvehicle: Boolean = false,
    var canStorevehicle: Boolean = false,
    var canDeletevehicledb: Boolean = false,
    /** Staff center → vehicle list: "teleport" to a vehicle parked outside */
    var canVehicleteleport: Boolean = false,
    /** Player actions: set a player's dimension (routing bucket) */
    var canSetdimension: Boolean = false,
    /** Player detail → "troll" tab, one right per effect group */
    var canTrollvisual: Boolean = false,
    var canTrollphysical: Boolean = false,
    var canTrollcontrol: Boolean = false,
    /** "Jobs" tab: set a job's ranks and locations in game (te_jobs) */
    var canEditjobs: Boolean = false,
    /** Dev tools → world: set blips, NPCs, elevators in game (te_world) */
    var canEditworld: Boolean = false,

    // ── Mass tools ──────────────────────────────────────────────────
    var canReviveall: Boolean = false,
    var canHealall: Boolean = false,
    var canArmorall: Boolean = false,
    var canGastankall: Boolean = false,
    var canCleararea: Boolean = false,
    var canClearvehicles: Boolean = false,
    var canKickall: Boolean = false,

    // ── Server-Tools ────────────────────────────────────────────────
    var canArmor: Boolean = false,
    var canGastank: Boolean = false,

    // ── Developer-Tools ─────────────────────────────────────────────
    var canShowcoords: Boolean = false,
    var canDevlaser: Boolean = false,
    var canCopyvector: Boolean = false,
    var canCopyheading: Boolean = false,

    // ── Team Chat ────────────────────────────────────────────────────
    var canHighTeamChat: Boolean = false,
    var canTeamChat: Boolean = false,
    var canGuideChat: Boolean = false,

    // ── Staff ────────────────────────────────────────────────────────
    var canDuty: Boolean = false,

    /** Servers the group applies on ([ServerScoped]); existing groups apply everywhere. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "server_scope", length = 16, nullable = false)
    override var serverScope: ServerScope = ServerScope.ALL,

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "ic_permission_group_server", joinColumns = [JoinColumn(name = "ic_permission_group_id")])
    @Column(name = "game_server_id", nullable = false)
    override var scopeServerIds: MutableSet<Long> = mutableSetOf(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) : ServerScoped {
    fun applyTo(target: IcPermissions) {
        if (canRevive)        target.canRevive        = true
        if (canHeal)          target.canHeal          = true
        if (canFreeze)        target.canFreeze        = true
        if (canGoto)          target.canGoto          = true
        if (canBring)         target.canBring         = true
        if (canSpectate)      target.canSpectate      = true
        if (canKill)          target.canKill          = true
        if (canTeleport)      target.canTeleport      = true
        if (canPlayerids)     target.canPlayerids     = true
        if (canKick)          target.canKick          = true
        if (canWarn)          target.canWarn          = true
        if (canBan)           target.canBan           = true
        if (canAnnouncement)  target.canAnnouncement  = true
        if (canNoclip)        target.canNoclip        = true
        if (canGodmode)       target.canGodmode       = true
        if (canInvisible)     target.canInvisible     = true
        if (canSuperjump)     target.canSuperjump     = true
        if (canSendpm)        target.canSendpm        = true
        if (canMarkplayer)    target.canMarkplayer    = true
        if (canClothing)      target.canClothing      = true
        if (canOpeninventory) target.canOpeninventory = true
        if (canClearinventory)target.canClearinventory= true
        if (canGiveitem)      target.canGiveitem      = true
        if (canDeleteitem)    target.canDeleteitem    = true
        if (canChangemoney)   target.canChangemoney   = true
        if (canChangejob)     target.canChangejob     = true
        if (canGiveped)       target.canGiveped       = true
        if (canGivevehicle)   target.canGivevehicle   = true
        if (canGivevehicledb) target.canGivevehicledb = true
        if (canDeletevehicle) target.canDeletevehicle = true
        if (canRepairvehicle)   target.canRepairvehicle   = true
        if (canStorevehicle)    target.canStorevehicle    = true
        if (canDeletevehicledb) target.canDeletevehicledb = true
        if (canVehicleteleport) target.canVehicleteleport = true
        if (canSetdimension) target.canSetdimension = true
        if (canTrollvisual)   target.canTrollvisual   = true
        if (canTrollphysical) target.canTrollphysical = true
        if (canTrollcontrol)  target.canTrollcontrol  = true
        if (canEditjobs)     target.canEditjobs     = true
        if (canEditworld)    target.canEditworld    = true
        if (canReviveall)     target.canReviveall     = true
        if (canHealall)       target.canHealall       = true
        if (canArmorall)      target.canArmorall      = true
        if (canGastankall)    target.canGastankall    = true
        if (canCleararea)     target.canCleararea     = true
        if (canClearvehicles) target.canClearvehicles = true
        if (canKickall)       target.canKickall       = true
        if (canArmor)         target.canArmor         = true
        if (canGastank)       target.canGastank       = true
        if (canShowcoords)    target.canShowcoords    = true
        if (canDevlaser)      target.canDevlaser      = true
        if (canCopyvector)    target.canCopyvector    = true
        if (canCopyheading)   target.canCopyheading   = true
        if (canHighTeamChat)  target.canHighTeamChat  = true
        if (canTeamChat)      target.canTeamChat      = true
        if (canGuideChat)     target.canGuideChat     = true
        if (canDuty)          target.canDuty          = true
    }
}
