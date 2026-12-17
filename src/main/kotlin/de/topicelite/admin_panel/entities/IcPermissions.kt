package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.GenerationType

@Entity
data class IcPermissions(
    // Player actions
    var canRevive: Boolean = false,
    var canHeal: Boolean = false,
    var canFreeze: Boolean = false,
    var canGoto: Boolean = false,
    var canBring: Boolean = false,
    var canSpectate: Boolean = false,
    var canKill: Boolean = false,

    /** Quick menu → teleport: waypoint / coordinates / back (not copying, that is `canCopyvector`) */
    var canTeleport: Boolean = false,

    /** Quick menu → player IDs: name tags above heads */
    var canPlayerids: Boolean = false,

    // Sanctions
    var canKick: Boolean = false,
    var canWarn: Boolean = false,
    var canBan: Boolean = false,
    var canAnnouncement: Boolean = false,

    // DevTools
    var canNoclip: Boolean = false,
    var canGodmode: Boolean = false,
    var canInvisible: Boolean = false,
    var canSuperjump: Boolean = false,

    // More player actions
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

    // Mass tools
    var canReviveall: Boolean = false,
    var canHealall: Boolean = false,
    var canArmorall: Boolean = false,
    var canGastankall: Boolean = false,
    var canCleararea: Boolean = false,
    var canClearvehicles: Boolean = false,
    var canKickall: Boolean = false,

    // Server tools
    var canArmor: Boolean = false,
    var canGastank: Boolean = false,

    // Developer tools
    var canShowcoords: Boolean = false,
    var canDevlaser: Boolean = false,
    var canCopyvector: Boolean = false,
    var canCopyheading: Boolean = false,

    // Delete vehicle
    var canDeletevehicle: Boolean = false,

    // Vehicle actions with their own right
    var canRepairvehicle: Boolean = false,
    var canStorevehicle: Boolean = false,
    var canDeletevehicledb: Boolean = false,

    /** Staff center → vehicle list: "teleport" to a vehicle parked outside */
    var canVehicleteleport: Boolean = false,

    /** Player actions: set a player's dimension (routing bucket) */
    var canSetdimension: Boolean = false,

    /** Player detail → "troll" tab: screen effects, visible only to the target */
    var canTrollvisual: Boolean = false,
    /** Player detail → "troll" tab: slap, trip, vehicle kick and similar forces */
    var canTrollphysical: Boolean = false,
    /** Player detail → "troll" tab: disturb the target's movement, steering and weapon */
    var canTrollcontrol: Boolean = false,

    /** "Jobs" tab: set a job's ranks and locations in game (te_jobs) */
    var canEditjobs: Boolean = false,

    /** Dev tools → world: set blips, NPCs, elevators in game (te_world) */
    var canEditworld: Boolean = false,

    // Team Chat
    var canHighTeamChat: Boolean = false,
    var canTeamChat: Boolean = false,
    var canGuideChat: Boolean = false,

    // Staff features
    var canDuty: Boolean = false,

    /** Individual exemption from mandatory duty: overrides group.dutyRequired */
    var dutyExempt: Boolean = false,

    // Legacy fields (no longer used, kept for DB compatibility)
    var canDutyexempt: Boolean = false,
    var canStaffcenter: Boolean = false,
    var canVehiclepage: Boolean = false,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    fun hasAnyPermission(): Boolean =
        canRevive || canHeal || canFreeze || canGoto || canBring || canSpectate || canKill ||
        canTeleport || canPlayerids ||
        canKick || canWarn || canBan || canAnnouncement ||
        canSendpm || canMarkplayer || canClothing || canOpeninventory || canClearinventory ||
        canGiveitem || canDeleteitem || canChangemoney || canChangejob || canGiveped ||
        canGivevehicle || canGivevehicledb || canDeletevehicle ||
        canRepairvehicle || canStorevehicle || canDeletevehicledb || canVehicleteleport || canSetdimension || canEditjobs || canEditworld ||
        canTrollvisual || canTrollphysical || canTrollcontrol ||
        canArmor || canGastank || canCleararea || canClearvehicles || canKickall ||
        canShowcoords || canDevlaser || canCopyvector || canCopyheading || dutyExempt ||
        canHighTeamChat || canTeamChat || canGuideChat || canDuty

    fun copyFrom(source: IcPermissions) {
        canRevive       = source.canRevive
        canHeal         = source.canHeal
        canFreeze       = source.canFreeze
        canGoto         = source.canGoto
        canBring        = source.canBring
        canSpectate     = source.canSpectate
        canKill         = source.canKill
        canTeleport     = source.canTeleport
        canPlayerids    = source.canPlayerids
        canKick         = source.canKick
        canWarn         = source.canWarn
        canBan          = source.canBan
        canAnnouncement = source.canAnnouncement
        canNoclip       = source.canNoclip
        canGodmode      = source.canGodmode
        canInvisible    = source.canInvisible
        canSuperjump    = source.canSuperjump
        canSendpm       = source.canSendpm
        canMarkplayer   = source.canMarkplayer
        canClothing     = source.canClothing
        canOpeninventory  = source.canOpeninventory
        canClearinventory = source.canClearinventory
        canGiveitem     = source.canGiveitem
        canDeleteitem   = source.canDeleteitem
        canChangemoney  = source.canChangemoney
        canChangejob    = source.canChangejob
        canGiveped      = source.canGiveped
        canGivevehicle  = source.canGivevehicle
        canGivevehicledb = source.canGivevehicledb
        canReviveall     = source.canReviveall
        canHealall       = source.canHealall
        canArmorall      = source.canArmorall
        canGastankall    = source.canGastankall
        canCleararea     = source.canCleararea
        canClearvehicles = source.canClearvehicles
        canKickall       = source.canKickall
        canArmor         = source.canArmor
        canGastank       = source.canGastank
        canShowcoords   = source.canShowcoords
        canDevlaser     = source.canDevlaser
        canCopyvector   = source.canCopyvector
        canCopyheading  = source.canCopyheading
        canDeletevehicle = source.canDeletevehicle
        canRepairvehicle   = source.canRepairvehicle
        canStorevehicle    = source.canStorevehicle
        canDeletevehicledb = source.canDeletevehicledb
        canVehicleteleport = source.canVehicleteleport
        canSetdimension = source.canSetdimension
        canTrollvisual   = source.canTrollvisual
        canTrollphysical = source.canTrollphysical
        canTrollcontrol  = source.canTrollcontrol
        canEditjobs     = source.canEditjobs
        canEditworld    = source.canEditworld
        canHighTeamChat = source.canHighTeamChat
        canTeamChat     = source.canTeamChat
        canGuideChat    = source.canGuideChat
        canDuty         = source.canDuty
        dutyExempt      = source.dutyExempt
        canDutyexempt   = source.canDutyexempt
        canStaffcenter  = source.canStaffcenter
        canVehiclepage  = source.canVehiclepage
    }
}
