package de.topicelite.admin_panel.models

/**
 * Gliederung der IC-Rechte (te_staff) für die Rechte-Ansichten — **eine** Quelle für
 * `admin/ic-groups.html` und die beiden IC-Formulare in `webuser/view.html` (global + je Charakter).
 *
 * Aufbau wie die Panel-Rechte (`templates.md` → „Rechte-Ansicht"): ein Block je Bereich des
 * IC-Menüs, kleinere Bereiche als Untergruppe. Die Templates rendern daraus Kacheln mit
 * `name = field`; Spring bindet sie unverändert an `IcPermissions` bzw. die Gruppen-Parameter.
 *
 * **Neues IC-Recht = eine Zeile hier** (plus das Feld in `IcPermissions`/`IcPermissionGroup` und
 * den Namen `team.ic.right.<feld>` in `i18n/team.properties` und `team_de.properties`).
 * Bis 23.10.2026 standen die Kacheln dreimal von Hand in den Templates — je Charakter fehlten dabei elf
 * Rechte, die sich dort gar nicht setzen ließen.
 */
object IcPermissionCatalog {

    /**
     * @param userOnly nur in den WebUser-Formularen (Feld gibt es in `IcPermissionGroup` nicht)
     * Name auf der Seite: Nachricht [labelKey] (`i18n/team.properties`).
     */
    data class Item(val field: String, val userOnly: Boolean = false) {
        // this.field: a bare `field` inside a getter is the backing field
        val labelKey: String get() = "team.ic.right." + this.field
    }

    /** [id] `null` = ohne Zwischenüberschrift; sonst Name = Nachricht [titleKey]. */
    data class Group(val id: String?, val items: List<Item>) {
        val titleKey: String? get() = id?.let { "team.ic.group.$it" }
    }

    data class Section(val id: String, val groups: List<Group>) {
        val titleKey: String get() = "team.ic.section.$id"
    }

    val sections: List<Section> = listOf(
        Section("dienst", listOf(
            Group(null, listOf(
                Item("canDuty"),
                Item("dutyExempt", userOnly = true),
            )),
        )),
        Section("spieler", listOf(
            Group("hilfe", listOf(
                Item("canRevive"),
                Item("canHeal"),
                Item("canArmor"),
                Item("canGastank"),
            )),
            Group("bewegen-beobachten", listOf(
                Item("canGoto"),
                Item("canBring"),
                Item("canFreeze"),
                Item("canSpectate"),
                Item("canSetdimension"),
                Item("canKill"),
            )),
            Group("troll", listOf(
                Item("canTrollvisual"),
                Item("canTrollphysical"),
                Item("canTrollcontrol"),
            )),
            Group("sanktionen", listOf(
                Item("canKick"),
                Item("canWarn"),
                Item("canBan"),
            )),
            Group("kontakt", listOf(
                Item("canSendpm"),
                Item("canMarkplayer"),
            )),
            Group("inventar-geld", listOf(
                Item("canOpeninventory"),
                Item("canClearinventory"),
                Item("canGiveitem"),
                Item("canDeleteitem"),
                Item("canChangemoney"),
            )),
            Group("charakter", listOf(
                Item("canChangejob"),
                Item("canClothing"),
                Item("canGiveped"),
            )),
        )),
        Section("fahrzeuge", listOf(
            Group(null, listOf(
                Item("canGivevehicle"),
                Item("canGivevehicledb"),
                Item("canDeletevehicle"),
                Item("canDeletevehicledb"),
                Item("canRepairvehicle"),
                Item("canStorevehicle"),
                Item("canVehicleteleport"),
            )),
        )),
        Section("eigener-spieler", listOf(
            Group("spielmodus", listOf(
                Item("canNoclip"),
                Item("canGodmode"),
                Item("canInvisible"),
                Item("canSuperjump"),
            )),
            Group("quick-menu", listOf(
                Item("canTeleport"),
                Item("canPlayerids"),
            )),
        )),
        Section("server", listOf(
            Group("massen-tools", listOf(
                Item("canReviveall"),
                Item("canHealall"),
                Item("canArmorall"),
                Item("canGastankall"),
                Item("canCleararea"),
                Item("canClearvehicles"),
                Item("canKickall"),
            )),
            Group("ankuendigungen", listOf(
                Item("canAnnouncement"),
            )),
        )),
        Section("team-chat", listOf(
            Group(null, listOf(
                Item("canHighTeamChat"),
                Item("canTeamChat"),
                Item("canGuideChat"),
            )),
        )),
        Section("dev-tools", listOf(
            Group("werkzeuge", listOf(
                Item("canShowcoords"),
                Item("canDevlaser"),
                Item("canCopyvector"),
                Item("canCopyheading"),
            )),
            Group("editoren", listOf(
                Item("canEditjobs"),
                Item("canEditworld"),
            )),
        )),
    )

    /** Für die Gruppen-Ansicht: ohne die Felder, die nur WebUser haben. */
    val groupSections: List<Section> = sections.map { s ->
        s.copy(groups = s.groups.map { g -> g.copy(items = g.items.filterNot { it.userOnly }) }.filter { it.items.isNotEmpty() })
    }.filter { it.groups.isNotEmpty() }
}
