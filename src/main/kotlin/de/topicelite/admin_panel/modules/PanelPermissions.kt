package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.Slugs
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.full.memberProperties

/**
 * One panel right. A core right is a Boolean column of [WebUserPermissions] (and the same-named column of
 * [ToolPermissionGroup]); a right of a script module ([column] = false, made with [forModule]) is a row in
 * `module_permission` (`WebUserPermissions.moduleRights`, `ToolPermissionGroup.moduleRights`).
 * Read either kind with `WebUserPermissions.has(key)`.
 *
 * [section] and [group] structure the rights pages, [modules] decides when the right is shown: as long as at
 * least one of its modules is on. Stored values stay untouched while a right is hidden.
 *
 * [adminOnly] = only an administrator grants or revokes it (also via tool groups).
 *
 * Name on screen: the message [labelKey] (`team.right.<key>`, bundle `i18n/team.properties`); [label] is the
 * German fallback while a right has no message yet (rights of script modules bring theirs in their own files).
 * [section] and [group] are identifiers, their names come from [PanelPermissions.sectionMessage]/[PanelPermissions.groupMessage].
 */
class PanelPermission(
    val key: String,
    val label: String,
    val section: String,
    val group: String?,
    val modules: Set<String>,
    val adminOnly: Boolean = false,
    val column: Boolean = true,
) {
    @Suppress("UNCHECKED_CAST")
    private val userProperty: KMutableProperty1<WebUserPermissions, Boolean>? = if (!column) null else
        WebUserPermissions::class.memberProperties.firstOrNull { it.name == key } as? KMutableProperty1<WebUserPermissions, Boolean>
            ?: error("WebUserPermissions has no property $key")

    @Suppress("UNCHECKED_CAST")
    private val groupProperty: KMutableProperty1<ToolPermissionGroup, Boolean>? = if (!column) null else
        ToolPermissionGroup::class.memberProperties.firstOrNull { it.name == key } as? KMutableProperty1<ToolPermissionGroup, Boolean>
            ?: error("ToolPermissionGroup has no property $key")

    init {
        require(column || WebUserPermissions::class.memberProperties.none { it.name == key }) {
            "Module right $key must not also be a column of WebUserPermissions"
        }
    }

    fun get(permissions: WebUserPermissions): Boolean =
        userProperty?.get(permissions) ?: (permissions.allRights || key in permissions.moduleRights)

    fun set(permissions: WebUserPermissions, value: Boolean) {
        val property = userProperty
        if (property != null) property.set(permissions, value)
        else if (value) permissions.moduleRights.add(key) else permissions.moduleRights.remove(key)
    }

    fun getIn(group: ToolPermissionGroup): Boolean = groupProperty?.get(group) ?: (key in group.moduleRights)

    fun setIn(group: ToolPermissionGroup, value: Boolean) {
        val property = groupProperty
        if (property != null) property.set(group, value)
        else if (value) group.moduleRights.add(key) else group.moduleRights.remove(key)
    }

    val labelKey: String get() = "team.right.$key"

    /** The name in the language of the request (template: `${@panelMessages.get(perm.labelMessage)}`). */
    val labelMessage: UiMessage get() = UiMessage(labelKey, fallback = label)

    override fun toString(): String = "PanelPermission($key)"

    companion object {
        /** A right of a script module, stored in `module_permission` instead of a column. */
        fun forModule(key: String, label: String, section: String, group: String?, vararg modules: String, adminOnly: Boolean = false) =
            PanelPermission(key, label, section, group, modules.toSet(), adminOnly, column = false)
    }
}

/** A block of the rights pages: one [section] with its sub-groups (a `null` title = no heading). */
data class PermissionSection(val title: String, val groups: List<PermissionGroup>) {
    val titleMessage: UiMessage get() = PanelPermissions.sectionMessage(title)
}

data class PermissionGroup(val title: String?, val permissions: List<PanelPermission>) {
    val titleMessage: UiMessage? get() = title?.let(PanelPermissions::groupMessage)
}

/**
 * Register of the core rights, in the order of the rights pages. A new core right = a column in
 * [WebUserPermissions] and [ToolPermissionGroup], a Liquibase changeset, and one line here.
 * `PanelRegistryTest` fails when a column is missing.
 * A right of a script module is no column: it comes from [ScriptModule.permissions]. All rights: [ModuleRegistry.permissions].
 */
object PanelPermissions {
    /** Core rights (columns); together with the rights of the script modules in [ModuleRegistry.permissions]. */
    val core: List<PanelPermission> = listOf(
        // Users
        p("canViewUser", "Benutzer anzeigen", "Benutzer", "Akte", "users"),
        p("canWarn", "Verwarnen", "Benutzer", "Sanktionen", "sanctions"),
        p("canTempBan", "Temporär bannen", "Benutzer", "Sanktionen", "sanctions"),
        p("canBan", "Permanent bannen", "Benutzer", "Sanktionen", "sanctions"),
        p("canRevokeWarn", "Verwarnung widerrufen", "Benutzer", "Sanktionen", "sanctions"),
        p("canRevokeTempBan", "Temp. Bann aufheben", "Benutzer", "Sanktionen", "sanctions"),
        p("canRevokeBan", "Perm. Bann aufheben", "Benutzer", "Sanktionen", "sanctions"),
        p("canMassRevokeBan", "Massen-Entbannung", "Benutzer", "Sanktionen", "mass-unban"),
        p("canImportData", "Daten importieren (txAdmin, Discord, Anti-Cheat, Dateien; nur Admin vergibt)", "Benutzer", "Import", "import", adminOnly = true),
        p("canDiscordTimeout", "Discord-Timeout vergeben", "Benutzer", "Discord-Sanktionen", "discord-sanctions"),
        p("canRevokeDiscordTimeout", "Discord-Timeout aufheben", "Benutzer", "Discord-Sanktionen", "discord-sanctions"),
        p("canDiscordBan", "Discord-Bann vergeben", "Benutzer", "Discord-Sanktionen", "discord-sanctions"),
        p("canRevokeDiscordBan", "Discord entbannen", "Benutzer", "Discord-Sanktionen", "discord-sanctions"),
        p("canCreateUserNotes", "Notizen erstellen", "Benutzer", "Notizen", "notes"),
        p("canEditUserNotes", "Notizen bearbeiten", "Benutzer", "Notizen", "notes"),
        p("canDeleteUserNotes", "Notizen löschen", "Benutzer", "Notizen", "notes"),
        p("canViewAndCreateAnalyzeNotes", "Analyse-Notizen anzeigen/erstellen", "Benutzer", "Notizen", "notes"),
        p("canEditAnalyzeNotes", "Analyse-Notizen bearbeiten", "Benutzer", "Notizen", "notes"),
        p("canDeleteAnalyzeNotes", "Analyse-Notizen löschen", "Benutzer", "Notizen", "notes"),
        p("canChangeObservation", "Beobachtung setzen", "Benutzer", "Beobachtung", "notes"),
        p("canChangeObservationAnalyse", "Analyse-Beobachtung setzen", "Benutzer", "Beobachtung", "notes"),

        // FiveM data
        p("canViewFiveMCharacterDetails", "Charakter-Details anzeigen", "FiveM Daten", "Charaktere", "characters"),
        p("canChangeNameForFiveMCharacter", "Charaktername ändern", "FiveM Daten", "Charaktere", "characters"),
        p("canChangeBirthdateForFiveMCharacter", "Geburtsdatum ändern", "FiveM Daten", "Charaktere", "characters"),
        p("canChangeLicenseForFiveMCharacter", "Lizenz ändern", "FiveM Daten", "Charaktere", "characters"),
        p("canChangeJobForFiveMCharacter", "Job / 2. Job ändern", "FiveM Daten", "Charaktere", "characters", "multijob"),
        p("canChangePhoneNumberForFiveMCharacter", "Telefonnummer ändern / Handy entfernen", "FiveM Daten", "Charaktere", "phone-numbers"),
        p("canRemoveItemForFiveMCharacter", "Items entfernen (Char & Fahrzeug)", "FiveM Daten", "Charaktere", "characters"),
        p("canGiveBundleToFiveMCharacter", "Bundles an Charaktere vergeben (Erstattung)", "FiveM Daten", "Charaktere", "characters"),
        p("canManageCharSlots", "Charakter-Slots verwalten", "FiveM Daten", "Charaktere", "characters"),
        p("canDeleteFiveMCharacter", "Charakter löschen", "FiveM Daten", "Charaktere", "characters"),
        p("canKickFiveMPlayer", "Spieler kicken", "FiveM Daten", "Charaktere", "characters"),
        p("canTriggerAnticheatMedia", "Anticheat Screenshot/Video", "FiveM Daten", "Charaktere", "characters"),
        p("canStoreFiveMVehicle", "Fahrzeug einparken", "FiveM Daten", "Fahrzeuge", "vehicles"),
        p("canChangePlateForFiveMVehicle", "Kennzeichen ändern", "FiveM Daten", "Fahrzeuge", "vehicles"),
        p("canDeleteFiveMVehicle", "Fahrzeug löschen", "FiveM Daten", "Fahrzeuge", "vehicles"),
        p("canViewFiveMStashes", "Lager einsehen (ox_inventory)", "FiveM Daten", "Lager", "stashes"),
        p("canRemoveItemFromFiveMStash", "Items aus Lagern entfernen", "FiveM Daten", "Lager", "stashes"),
        p("canViewFiveMPhoneApps", "Handy-Apps einsehen (LB-Phone)", "FiveM Daten", "Handy-Apps", "phone-apps"),
        p("canEditFiveMPhoneApps", "Handy-Apps bearbeiten", "FiveM Daten", "Handy-Apps", "phone-apps"),
        p("canViewLiveMap", "LiveMap anzeigen", "FiveM Daten", "LiveMap", "livemap"),

        // FiveM Config
        p("canManageItems", "Items verwalten", "FiveM Config", "Items, Shops, Crafting", "inventory"),
        p("canManageShops", "Shops verwalten", "FiveM Config", "Items, Shops, Crafting", "inventory"),
        p("canManageCrafting", "Crafting verwalten", "FiveM Config", "Items, Shops, Crafting", "inventory"),
        p("canEditItemRawLua", "Raw-Lua bearbeiten (Items, Shops, Ankauf, Skript-Module)", "FiveM Config", "Items, Shops, Crafting", "inventory"),

        // Economy

        // txAdmin
        p("canControlTxAdminTest", "Server starten, stoppen, neu starten", "txAdmin", "Testserver", "txadmin"),
        p("canManageTxAdminScheduleTest", "Restart-Plan ändern", "txAdmin", "Testserver", "txadmin"),
        p("canViewTxAdminResourcesTest", "Resources ansehen", "txAdmin", "Testserver", "txadmin"),
        p("canManageTxAdminResourcesTest", "Resources steuern", "txAdmin", "Testserver", "txadmin"),
        p("canViewTxAdminConsoleTest", "Live-Konsole mitlesen", "txAdmin", "Testserver", "txadmin"),
        p("canUseTxAdminConsoleTest", "Befehle in die Konsole eingeben", "txAdmin", "Testserver", "txadmin"),
        p("canViewTxAdminLogsTest", "Logs & Panel-Protokoll ansehen", "txAdmin", "Testserver", "txadmin"),
        p("canManageTxAdminConfigsTest", "Configs: alle Dateien, anlegen, Zugriff vergeben (nur Admin vergibt)", "txAdmin", "Testserver", "txadmin-configs", adminOnly = true),
        p("canControlTxAdminLive", "Server starten, stoppen, neu starten", "txAdmin", "Live-Server", "txadmin"),
        p("canManageTxAdminScheduleLive", "Restart-Plan ändern", "txAdmin", "Live-Server", "txadmin"),
        p("canViewTxAdminResourcesLive", "Resources ansehen", "txAdmin", "Live-Server", "txadmin"),
        p("canViewTxAdminConsoleLive", "Live-Konsole mitlesen", "txAdmin", "Live-Server", "txadmin"),
        p("canUseTxAdminConsoleLive", "Befehle in die Konsole eingeben", "txAdmin", "Live-Server", "txadmin"),
        p("canViewTxAdminLogsLive", "Logs & Panel-Protokoll ansehen", "txAdmin", "Live-Server", "txadmin"),
        p("canManageTxAdminConfigsLive", "Configs: alle Dateien, anlegen, Zugriff vergeben (nur Admin vergibt)", "txAdmin", "Live-Server", "txadmin-configs", adminOnly = true),
        p("canUpdateResourcesTest", "te-Resources aktualisieren (nur Admin vergibt)", "Updates", "Testserver", "resource-updates", adminOnly = true),
        p("canUpdateResourcesLive", "te-Resources auf Live übernehmen (nur Admin vergibt)", "Updates", "Live-Server", "resource-updates", adminOnly = true),
        p("canManageMaintenance", "Wartungsmodus verwalten (Server dieses Panels)", "txAdmin", "Wartungsmodus", "maintenance"),

        // Activities
        p("canViewFiveMPlayerActivity", "Spieler-Aktivitäten anzeigen", "Aktivitäten", "FiveM & Benutzer", "characters"),
        p("canViewUserSanctionsActivity", "Sanktions-Aktivitäten anzeigen", "Aktivitäten", "FiveM & Benutzer", "sanctions"),
        p("canViewSupportActivity", "Support-Aktivität anzeigen", "Aktivitäten", "Support", "support-activity"),
        p("canEditSupportActivity", "Support-Aktivität bearbeiten", "Aktivitäten", "Support", "support-activity"),
        p("canViewSupportRatings", "Support-Bewertungen ansehen", "Aktivitäten", "Support", "support-ratings"),
        p("canDeleteSupportRatings", "Support-Bewertungen löschen", "Aktivitäten", "Support", "support-ratings"),
        p("canViewTicketTranscripts", "Ticket-Übersicht & Transcripts anzeigen", "Aktivitäten", "Tickets & Einreise", "tickets"),
        p("canViewTickets", "Ticket-Seite anzeigen (Formular, Plane)", "Aktivitäten", "Tickets & Einreise", "tickets"),
        p("canViewIngameReports", "Reports aus dem Spiel ansehen (mit Screenshots)", "Aktivitäten", "Tickets & Einreise", "ingame-reports"),
        p("canBlockReports", "Report-Verbot vergeben", "Aktivitäten", "Tickets & Einreise", "ingame-reports"),
        p("canWhitelist", "Whitelist erteilen", "Aktivitäten", "Tickets & Einreise", "immigration"),
        p("canRevokeWhitelist", "Whitelist entziehen", "Aktivitäten", "Tickets & Einreise", "immigration"),

        // Team
        p("canViewWebUser", "Team anzeigen", "Team", null, "users"),
        p("canEditWebUserProfile", "Teamprofil bearbeiten", "Team", null, "users", adminOnly = true),
        p("canBlockWebUser", "Team blockieren", "Team", null, "users"),
        p("canManageIcRights", "IC-Rechte verwalten", "Team", null, "ic-menu", adminOnly = true),
        p("canChangePermission", "Berechtigungen & Gruppen verwalten", "Team", null, "users", adminOnly = true),
        p("canManageGrafana", "Grafana-Zugänge verwalten (nur Admin vergibt)", "Team", null, "grafana", adminOnly = true),

        // Factions
        p("canViewFactions", "Fraktionen einsehen", "Fraktionen", null, "factions"),
        p("canManageFactions", "Fraktionen verwalten", "Fraktionen", null, "factions"),

        // Templates & embeds
        p("canCreateAndEditTemplates", "Templates erstellen/bearbeiten", "Vorlagen & Embeds", "Sanktions-Vorlagen", "sanctions"),
        p("canDeleteTemplates", "Templates löschen", "Vorlagen & Embeds", "Sanktions-Vorlagen", "sanctions"),
        p("canUseEmbedBuilder", "Embed Builder nutzen", "Vorlagen & Embeds", "Embeds", "embed-builder"),
        p("canManageEmbedTemplates", "Embed Templates verwalten", "Vorlagen & Embeds", "Embeds", "embed-builder"),
        p("canManageEmbedPermissions", "Embed Channel-Berechtigungen verwalten", "Vorlagen & Embeds", "Embeds", "embed-builder"),

        // Twitch
        p("canManageTwitchStreamers", "Streamer verwalten", "Twitch", null, "twitch"),
        p("canManageTwitchConfig", "Twitch-Konfiguration", "Twitch", null, "twitch"),

        // Deploy & Server
        p("canCreateDeployRequest", "Deploy-Anfragen erstellen", "Deploy & Server", "Deploy", "deploy"),
        p("canManageDeployRequests", "Deploy-Anfragen verwalten & Changelog senden", "Deploy & Server", "Deploy", "deploy", "changelog"),
        p("canTransferDeployRequestsTest", "Deploy-Anfragen auf Testserver übertragen", "Deploy & Server", "Deploy", "deploy"),
        p("canTransferDeployRequestsLive", "Deploy-Anfragen auf Live-Server übertragen", "Deploy & Server", "Deploy", "deploy"),
        p("canUseApiTokens", "Persönliche API-Tokens erstellen (nur Admin vergibt)", "Deploy & Server", "Deploy", "api-tokens", adminOnly = true),
        p("canRestartTestServer", "Testserver neustarten", "Deploy & Server", "Server", "inventory", "txadmin"),

        // Security
        p("canViewSecurityConfig", "Security Konfiguration anzeigen", "Security", null, "security"),
        p("canEditSecurityConfig", "Security Konfiguration bearbeiten", "Security", null, "security"),
        p("canViewSecurityWhitelist", "Security Whitelist anzeigen", "Security", null, "security"),
        p("canEditSecurityWhitelist", "Security Whitelist bearbeiten", "Security", null, "security"),
        p("canRunCheaterStatsChecks", "CheaterStats-Prüfungen auslösen (kostet Tokens)", "Security", null, "cheaterstats"),

        // Administration
        p("canManageFivemRights", "FiveM-Rechte verwalten", "Administration", null, "ic-menu", adminOnly = true),
        p("canManageICMenuRights", "IC-Menü-Gruppen verwalten", "Administration", null, "ic-menu", adminOnly = true),
        p("canManageTicketConfig", "Ticket-Konfiguration verwalten", "Administration", null, "tickets", "ticket-form"),
        p("canManageQuickLinks", "Quick Links verwalten", "Administration", null, "quicklinks"),
        p("canManageDiscordCommunity", "Discord-Community verwalten (Begrüßung, Verifizierung, Rollenvergabe)", "Administration", null, "discord-community"),
        p("canManageDiscordLogs", "Discord-Logs verwalten", "Administration", null, "discord-logs"),
    )

    /** Name of a [PanelPermission.section]: message `team.right.section.<slug>`, the identifier itself as fallback. */
    fun sectionMessage(section: String): UiMessage = UiMessage(SECTION_KEY + slug(section), fallback = section)

    /** Name of a [PanelPermission.group]: message `team.right.group.<slug>`, the identifier itself as fallback. */
    fun groupMessage(group: String): UiMessage = UiMessage(GROUP_KEY + slug(group), fallback = group)

    private const val SECTION_KEY = "team.right.section."
    private const val GROUP_KEY = "team.right.group."

    /** "FiveM Daten" → `fivem-daten`, "Items, Shops, Crafting" → `items-shops-crafting`. */
    fun slug(text: String): String = Slugs.of(text)

    /** Sections and groups of [permissions], keeping the register order. Empty groups and sections drop out. */
    fun sections(permissions: List<PanelPermission>): List<PermissionSection> =
        permissions.groupBy { it.section }.map { (section, inSection) ->
            PermissionSection(section, inSection.groupBy { it.group }.map { (group, list) -> PermissionGroup(group, list) })
        }

    private fun p(key: String, label: String, section: String, group: String?, vararg modules: String, adminOnly: Boolean = false) =
        PanelPermission(key, label, section, group, modules.toSet(), adminOnly)
}
