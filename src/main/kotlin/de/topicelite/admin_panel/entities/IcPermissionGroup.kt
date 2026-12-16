package de.topicelite.admin_panel.entities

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

    /** Mitglieder dieser Gruppe müssen on-duty sein um IC-Aktionen auszuführen */
    var dutyRequired: Boolean = false,

    // ── Spieler-Aktionen ────────────────────────────────────────────
    var canRevive: Boolean = false,
    var canHeal: Boolean = false,
    var canFreeze: Boolean = false,
    var canGoto: Boolean = false,
    var canBring: Boolean = false,
    var canSpectate: Boolean = false,
    var canKill: Boolean = false,

    /** Quick Menu → Teleport: Wegpunkt / Koordinaten / Zurück (Kopieren hängt an `canCopyvector`) */
    var canTeleport: Boolean = false,
    /** Quick Menu → Spieler-IDs: Nametags über den Köpfen */
    var canPlayerids: Boolean = false,

    // ── Sanktionen ──────────────────────────────────────────────────
    var canKick: Boolean = false,
    var canWarn: Boolean = false,
    var canBan: Boolean = false,
    var canAnnouncement: Boolean = false,

    // ── Spieler-Modus ───────────────────────────────────────────────
    var canNoclip: Boolean = false,
    var canGodmode: Boolean = false,
    var canInvisible: Boolean = false,
    var canSuperjump: Boolean = false,

    // ── Erweiterte Spieler-Aktionen ─────────────────────────────────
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
    /** Staff Center → Fahrzeugliste: „Teleport" zu einem draußen stehenden Fahrzeug */
    var canVehicleteleport: Boolean = false,
    /** Spieler-Aktionen: Dimension (Routing Bucket) eines Spielers setzen */
    var canSetdimension: Boolean = false,
    /** Spieler-Detail → Reiter „Troll", je Effektgruppe ein Recht */
    var canTrollvisual: Boolean = false,
    var canTrollphysical: Boolean = false,
    var canTrollcontrol: Boolean = false,
    /** Reiter „Jobs": Ränge und Standorte eines Jobs ingame setzen (te_jobs) */
    var canEditjobs: Boolean = false,
    /** Dev Tools → Welt: Blips, NPCs, Fahrstühle ingame setzen (te_world) */
    var canEditworld: Boolean = false,

    // ── Massen-Tools ────────────────────────────────────────────────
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

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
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
