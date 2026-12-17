package de.topicelite.admin_panel.models

/**
 * Layout of the IC rights (te_staff) for the rights views: the **single** source for
 * `admin/ic-groups.html` and both IC forms in `webuser/view.html` (global + per character).
 *
 * Built like the panel rights: one block per area of the IC menu, smaller areas as subgroups. The
 * templates render tiles with `name = field`; Spring binds them unchanged to `IcPermissions` or the
 * group parameters.
 *
 * **New IC right = one line here** (plus the field in `IcPermissions`/`IcPermissionGroup` and the name
 * `team.ic.right.<field>` in `i18n/team.properties` and `team_de.properties`).
 */
object IcPermissionCatalog {

    /**
     * @param userOnly only in the WebUser forms (`IcPermissionGroup` has no such field)
     */
    data class Item(val field: String, val userOnly: Boolean = false) {
        // this.field: a bare `field` inside a getter is the backing field
        val labelKey: String get() = "team.ic.right." + this.field
    }

    /** [id] `null` = no subheading. */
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

    /** For the group view: without the fields only WebUsers have. */
    val groupSections: List<Section> = sections.map { s ->
        s.copy(groups = s.groups.map { g -> g.copy(items = g.items.filterNot { it.userOnly }) }.filter { it.items.isNotEmpty() })
    }.filter { it.groups.isNotEmpty() }
}
