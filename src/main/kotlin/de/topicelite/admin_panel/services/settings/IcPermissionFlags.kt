package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.IcPermissions
import kotlin.reflect.KMutableProperty1

/**
 * Die Schalter von [IcPermissions] als Listen, damit Gruppe, globale und Charakter-Rechte an einer
 * Stelle per Oder zusammenkommen. Die Altfelder (`canDutyexempt`, `canStaffcenter`, `canVehiclepage`)
 * fehlen absichtlich.
 */
internal object IcPermissionFlags {

    /** Alle Rechte, die das IC-Menü kennt — ohne die Ausnahme `dutyExempt`. */
    val RIGHTS: List<KMutableProperty1<IcPermissions, Boolean>> = listOf(
        IcPermissions::canRevive, IcPermissions::canHeal, IcPermissions::canFreeze, IcPermissions::canGoto,
        IcPermissions::canBring, IcPermissions::canSpectate, IcPermissions::canKill, IcPermissions::canTeleport,
        IcPermissions::canPlayerids, IcPermissions::canKick, IcPermissions::canWarn, IcPermissions::canBan,
        IcPermissions::canAnnouncement, IcPermissions::canNoclip, IcPermissions::canGodmode,
        IcPermissions::canInvisible, IcPermissions::canSuperjump, IcPermissions::canSendpm,
        IcPermissions::canMarkplayer, IcPermissions::canClothing, IcPermissions::canOpeninventory,
        IcPermissions::canClearinventory, IcPermissions::canGiveitem, IcPermissions::canDeleteitem,
        IcPermissions::canChangemoney, IcPermissions::canChangejob, IcPermissions::canGiveped,
        IcPermissions::canGivevehicle, IcPermissions::canGivevehicledb, IcPermissions::canDeletevehicle,
        IcPermissions::canRepairvehicle, IcPermissions::canStorevehicle, IcPermissions::canDeletevehicledb,
        IcPermissions::canVehicleteleport, IcPermissions::canSetdimension, IcPermissions::canTrollvisual,
        IcPermissions::canTrollphysical, IcPermissions::canTrollcontrol, IcPermissions::canEditjobs,
        IcPermissions::canEditworld, IcPermissions::canReviveall, IcPermissions::canHealall,
        IcPermissions::canArmorall, IcPermissions::canGastankall, IcPermissions::canArmor,
        IcPermissions::canGastank, IcPermissions::canCleararea, IcPermissions::canClearvehicles,
        IcPermissions::canKickall, IcPermissions::canShowcoords, IcPermissions::canDevlaser,
        IcPermissions::canCopyvector, IcPermissions::canCopyheading, IcPermissions::canHighTeamChat,
        IcPermissions::canTeamChat, IcPermissions::canGuideChat, IcPermissions::canDuty,
    )

    /**
     * [RIGHTS] plus `dutyExempt` — was beim Zusammenführen zählt: Gruppe und individuelle Rechte eines
     * Teammitglieds bzw. eines Charakters, ebenso globale und Charakter-Rechte. Jedes individuell vergebene
     * Recht wirkt, auch `canArmor`/`canGastank` und am Charakter die Team-Chats.
     */
    val ALL: List<KMutableProperty1<IcPermissions, Boolean>> = RIGHTS + IcPermissions::dutyExempt

    /** Setzt in [target] jeden Schalter aus [flags], der in [source] an ist. */
    fun orInto(target: IcPermissions, source: IcPermissions, flags: List<KMutableProperty1<IcPermissions, Boolean>>) {
        flags.forEach { flag -> flag.set(target, flag.get(target) || flag.get(source)) }
    }

    fun hasAnyRight(permissions: IcPermissions): Boolean = RIGHTS.any { it.get(permissions) }

    /**
     * Die Rechte unter den Namen, die te_staff erwartet (`/api/internal/admin/char-config`). Die Reihenfolge
     * ist die der JSON-Antwort.
     */
    fun apiMap(ic: IcPermissions): Map<String, Boolean> = linkedMapOf(
        "kick" to ic.canKick,
        "ban" to ic.canBan,
        "warn" to ic.canWarn,
        "revive" to ic.canRevive,
        "heal" to ic.canHeal,
        "kill" to ic.canKill,
        "freeze" to ic.canFreeze,
        "goto" to ic.canGoto,
        "bring" to ic.canBring,
        "spectate" to ic.canSpectate,
        "teleport" to ic.canTeleport,
        "playerids" to ic.canPlayerids,
        "announcement" to ic.canAnnouncement,
        "noclip" to ic.canNoclip,
        "godmode" to ic.canGodmode,
        "invisible" to ic.canInvisible,
        "superjump" to ic.canSuperjump,
        "sendpm" to ic.canSendpm,
        "markplayer" to ic.canMarkplayer,
        "clothing" to ic.canClothing,
        "openinventory" to ic.canOpeninventory,
        "clearinventory" to ic.canClearinventory,
        "giveitem" to ic.canGiveitem,
        "deleteitem" to ic.canDeleteitem,
        "changemoney" to ic.canChangemoney,
        "changejob" to ic.canChangejob,
        "giveped" to ic.canGiveped,
        "givevehicle" to ic.canGivevehicle,
        "givevehicledb" to ic.canGivevehicledb,
        "deletevehicle" to ic.canDeletevehicle,
        "repairvehicle" to ic.canRepairvehicle,
        "storevehicle" to ic.canStorevehicle,
        "deletevehicledb" to ic.canDeletevehicledb,
        "vehicleteleport" to ic.canVehicleteleport,
        "setdimension" to ic.canSetdimension,
        "trollvisual" to ic.canTrollvisual,
        "trollphysical" to ic.canTrollphysical,
        "trollcontrol" to ic.canTrollcontrol,
        "editjobs" to ic.canEditjobs,
        "editworld" to ic.canEditworld,
        "reviveall" to ic.canReviveall,
        "healall" to ic.canHealall,
        "armorall" to ic.canArmorall,
        "gastankall" to ic.canGastankall,
        "armor" to ic.canArmor,
        "gastank" to ic.canGastank,
        "cleararea" to ic.canCleararea,
        "clearvehicles" to ic.canClearvehicles,
        "kickall" to ic.canKickall,
        "showcoords" to ic.canShowcoords,
        "devlaser" to ic.canDevlaser,
        "copyvector" to ic.canCopyvector,
        "copyheading" to ic.canCopyheading,
        "highteamchat" to ic.canHighTeamChat,
        "teamchat" to ic.canTeamChat,
        "guidechat" to ic.canGuideChat,
        "duty" to ic.canDuty,
        "dutyexempt" to ic.dutyExempt,
    )
}
