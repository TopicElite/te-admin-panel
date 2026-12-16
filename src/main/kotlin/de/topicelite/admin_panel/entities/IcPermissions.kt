package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.GenerationType

@Entity
data class IcPermissions(
    // Spieler-Aktionen (bestehend)
    var canRevive: Boolean = false,
    var canHeal: Boolean = false,
    var canFreeze: Boolean = false,
    var canGoto: Boolean = false,
    var canBring: Boolean = false,
    var canSpectate: Boolean = false,
    var canKill: Boolean = false,

    /** Quick Menu → Teleport: Wegpunkt / Koordinaten / Zurück (nicht das Kopieren, das ist `canCopyvector`) */
    var canTeleport: Boolean = false,

    /** Quick Menu → Spieler-IDs: Nametags über den Köpfen */
    var canPlayerids: Boolean = false,

    // Sanktionen (bestehend)
    var canKick: Boolean = false,
    var canWarn: Boolean = false,
    var canBan: Boolean = false,
    var canAnnouncement: Boolean = false,

    // DevTools (bestehend)
    var canNoclip: Boolean = false,
    var canGodmode: Boolean = false,
    var canInvisible: Boolean = false,
    var canSuperjump: Boolean = false,

    // Neue Spieler-Aktionen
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

    // Massen-Tools
    var canReviveall: Boolean = false,
    var canHealall: Boolean = false,
    var canArmorall: Boolean = false,
    var canGastankall: Boolean = false,
    var canCleararea: Boolean = false,
    var canClearvehicles: Boolean = false,
    var canKickall: Boolean = false,

    // Neue Server-Tools
    var canArmor: Boolean = false,
    var canGastank: Boolean = false,

    // Neue Developer-Tools
    var canShowcoords: Boolean = false,
    var canDevlaser: Boolean = false,
    var canCopyvector: Boolean = false,
    var canCopyheading: Boolean = false,

    // Neu: Fahrzeug löschen
    var canDeletevehicle: Boolean = false,

    // Fahrzeug-Aktionen mit eigenem Recht
    var canRepairvehicle: Boolean = false,
    var canStorevehicle: Boolean = false,
    var canDeletevehicledb: Boolean = false,

    /** Staff Center → Fahrzeugliste: „Teleport" zu einem draußen stehenden Fahrzeug */
    var canVehicleteleport: Boolean = false,

    /** Spieler-Aktionen: Dimension (Routing Bucket) eines Spielers setzen */
    var canSetdimension: Boolean = false,

    /** Spieler-Detail → Reiter „Troll": Bildeffekte, nur beim Ziel sichtbar */
    var canTrollvisual: Boolean = false,
    /** Spieler-Detail → Reiter „Troll": Ohrfeige, Stolpern, Fahrzeug-Kick und ähnliche Kräfte */
    var canTrollphysical: Boolean = false,
    /** Spieler-Detail → Reiter „Troll": Bewegung, Lenkung und Waffe des Ziels stören */
    var canTrollcontrol: Boolean = false,

    /** Reiter „Jobs": Ränge und Standorte eines Jobs ingame setzen (te_jobs) */
    var canEditjobs: Boolean = false,

    /** Dev Tools → Welt: Blips, NPCs, Fahrstühle ingame setzen (te_world) */
    var canEditworld: Boolean = false,

    // Team Chat
    var canHighTeamChat: Boolean = false,
    var canTeamChat: Boolean = false,
    var canGuideChat: Boolean = false,

    // Staff-Features
    var canDuty: Boolean = false,

    /** Individuelle Duty-Pflicht-Ausnahme: überschreibt group.dutyRequired */
    var dutyExempt: Boolean = false,

    // Legacy-Felder (nicht mehr aktiv genutzt, bleiben für DB-Kompatibilität)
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
