package de.topicelite.admin_panel.entities

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Transient
import org.hibernate.annotations.BatchSize
import kotlin.reflect.KMutableProperty
import kotlin.reflect.KProperty1
import kotlin.reflect.full.memberProperties
import jakarta.persistence.GenerationType

/**
 * Panel rights of one team member. Core rights are Boolean columns; rights of script modules are rows in
 * `module_permission` ([moduleRights]). Read any right with [has]. Register of all rights:
 * `modules/ModuleRegistry.permissions` (a new right: `modules/PanelPermissions`).
 */
@Entity
data class WebUserPermissions(
    // User
    var canViewUser: Boolean = false,
    var canWarn: Boolean = false,
    var canRevokeWarn: Boolean = false,
    var canTempBan: Boolean = false,
    var canRevokeTempBan: Boolean = false,
    var canBan: Boolean = false,
    var canRevokeBan: Boolean = false,
    /** Massen-Entbannung (`/bans/mass-unban`) — wirkt nur zusammen mit [canRevokeBan]. */
    var canMassRevokeBan: Boolean = false,
    /** Import-Bereich (`/import`): txAdmin, Discord, Anti-Cheat, Dateien; nur ein Admin vergibt es. */
    var canImportData: Boolean = false,
    /** Discord-Timeout vergeben (Panel → Discord, `DiscordSanctionService`). */
    var canDiscordTimeout: Boolean = false,
    var canRevokeDiscordTimeout: Boolean = false,
    /** Vom Discord-Server bannen. */
    var canDiscordBan: Boolean = false,
    var canRevokeDiscordBan: Boolean = false,
    var canWhitelist: Boolean = false,
    var canRevokeWhitelist: Boolean = false,
    var canCreateUserNotes: Boolean = false,
    var canEditUserNotes: Boolean = false,
    var canDeleteUserNotes: Boolean = false,
    var canChangeObservation: Boolean = false,
    var canViewUserSanctionsActivity: Boolean = false,
    //Analyse
    var canViewAndCreateAnalyzeNotes: Boolean = false,
    var canEditAnalyzeNotes: Boolean = false,
    var canDeleteAnalyzeNotes: Boolean = false,
    var canChangeObservationAnalyse: Boolean = false,

    // WebUser
    var canViewWebUser: Boolean = false,
    var canBlockWebUser: Boolean = false,
    var canManageIcRights: Boolean = false,
    var canEditWebUserProfile: Boolean = false,
    var canChangePermission: Boolean = false,
    var canViewSupportActivity: Boolean = false,
    var canEditSupportActivity: Boolean = false,
    var canViewSupportRatings: Boolean = false,
    var canDeleteSupportRatings: Boolean = false,
    /** `/support/reports`: Reports aus dem Spiel mit Spielerliste und Screenshots ansehen (`reports.md`). */
    var canViewIngameReports: Boolean = false,
    /** Report-Verbot eines Spielers setzen/aufheben (`reports.md`). */
    var canBlockReports: Boolean = false,
    var canManageFivemRights: Boolean = false,
    var canManageICMenuRights: Boolean = false,

    // Templates
    var canCreateAndEditTemplates: Boolean = false,
    var canDeleteTemplates: Boolean = false,

    // FiveM
    var canViewFiveMCharacterDetails: Boolean = false,
    var canViewFiveMPlayerActivity: Boolean = false,
    var canChangeNameForFiveMCharacter: Boolean = false,
    var canChangeBirthdateForFiveMCharacter: Boolean = false,
    var canChangeLicenseForFiveMCharacter: Boolean = false,
    var canChangeJobForFiveMCharacter: Boolean = false,
    var canRemoveItemForFiveMCharacter: Boolean = false,
    var canChangePhoneNumberForFiveMCharacter: Boolean = false,
    /** Bundle (`te_bundle`) an einen Charakter vergeben — Erstattung, online wie offline. */
    var canGiveBundleToFiveMCharacter: Boolean = false,
    var canTriggerAnticheatMedia: Boolean = false,
    var canKickFiveMPlayer: Boolean = false,
    var canStoreFiveMVehicle: Boolean = false,
    var canChangePlateForFiveMVehicle: Boolean = false,
    /** Fahrzeug samt allem, was am Kennzeichen hängt, aus der Game-DB löschen (mit SQL-Backup). */
    var canDeleteFiveMVehicle: Boolean = false,
    /** Lager (ox_inventory-Stashes) suchen und einsehen — auch Fraktions- und Firmenlager. */
    var canViewFiveMStashes: Boolean = false,
    /** Items aus einem Lager entfernen; getrennt von `canRemoveItemForFiveMCharacter`. */
    var canRemoveItemFromFiveMStash: Boolean = false,
    /** Handy-Apps eines Charakters einsehen (LB-Phone: Kontakte, Nachrichten, Social, Wallet, Fotos). */
    var canViewFiveMPhoneApps: Boolean = false,
    /** Handy-Apps eines Charakters bearbeiten — nur offline, mit SQL-Backup je Eingriff. */
    var canEditFiveMPhoneApps: Boolean = false,
    var canManageGrafana: Boolean = false,
    var canDeleteFiveMCharacter: Boolean = false,
    var canManageCharSlots: Boolean = false,

    // Security
    var canViewSecurityConfig: Boolean = false,
    var canEditSecurityConfig: Boolean = false,
    /**
     * Darf CheaterStats-Prüfungen **auslösen**.
     *
     * Bewusst getrennt vom Ansehen (`canViewUser`): Jeder Abruf kostet Tokens aus dem gekauften
     * Kontingent — `acbans` und `ws` je 25. Die gespeicherten Ergebnisse sehen weiterhin alle,
     * die eine Nutzerakte öffnen dürfen.
     */
    var canRunCheaterStatsChecks: Boolean = false,
    var canViewSecurityWhitelist: Boolean = false,
    var canEditSecurityWhitelist: Boolean = false,

    // LiveMap
    var canViewLiveMap: Boolean = false,

    // Tickets
    var canManageTicketConfig: Boolean = false,
    var canViewTicketTranscripts: Boolean = false,
    /** Ticket-Seite `/tickets/<nummer>` (Formular, Plane-Verknüpfung). Zusätzlich Rolle der Kategorie nötig. */
    var canViewTickets: Boolean = false,

    // Deploy-Workflow
    var canCreateDeployRequest: Boolean = false,
    var canManageDeployRequests: Boolean = false,
    var canTransferDeployRequestsTest: Boolean = false,
    var canTransferDeployRequestsLive: Boolean = false,
    /**
     * Persönliche API-Tokens unter `/profile/api-tokens` erstellen (`/api/v1/…`, Bearer). Ein Token kann nie
     * mehr als sein Besitzer: jeder Scope hängt zusätzlich an seinem eigenen Recht. Vergibt nur ein Admin.
     */
    var canUseApiTokens: Boolean = false,

    // Embed-Builder
    var canUseEmbedBuilder: Boolean = false,
    var canManageEmbedTemplates: Boolean = false,
    var canManageEmbedPermissions: Boolean = false,

    // Item-/Shop-Verwaltung
    var canManageItems: Boolean = false,
    var canManageShops: Boolean = false,
    var canManageCrafting: Boolean = false,
    /**
     * Raw-Lua eines Items sehen und ändern. Der Text geht ungeprüft 1:1 nach `ox_inventory/data/items.lua`
     * (z. B. `server.export`) — deshalb getrennt von `canManageItems`. Ohne das Recht bleibt ein
     * vorhandener Wert beim Speichern unverändert stehen.
     *
     * Gilt trotz des Namens auch für Raw-Lua von Shops und Ankauf-Shops und das Zusatz-Lua einer Shop-Zeile
     * (`ShopCraftingService`), dazu für Raw-Lua in Skript-Modulen (Garagen): alles läuft im Server-Lua-State.
     */
    var canEditItemRawLua: Boolean = false,

    // Testserver
    var canRestartTestServer: Boolean = false,

    // txAdmin (/fivem/txadmin) — je Art des Servers (GameServerKind) ein Satz. Resources steuern gibt es nur für
    // Testserver: auf Live-Servern laufen Resources ausschließlich über die Konsole. Details: docs/handbook/txadmin.md
    // ── Testserver ──
    /** FXServer starten, stoppen, neu starten. */
    var canControlTxAdminTest: Boolean = false,
    /** Restart-Plan ändern. */
    var canManageTxAdminScheduleTest: Boolean = false,
    /** Resource-Liste mit Status ansehen. */
    var canViewTxAdminResourcesTest: Boolean = false,
    /** Resources starten/stoppen/ensure/restart/refresh. */
    var canManageTxAdminResourcesTest: Boolean = false,
    /** Live-Konsole mitlesen. */
    var canViewTxAdminConsoleTest: Boolean = false,
    /** Befehle in die Live-Konsole eingeben — beliebige Codeausführung, jeder Befehl wird protokolliert. */
    var canUseTxAdminConsoleTest: Boolean = false,
    /** txAdmin-Logs (System, Aktionen, Server-Log) und Panel-Protokoll ansehen. */
    var canViewTxAdminLogsTest: Boolean = false,
    // ── Live-Server ──
    /** FXServer starten, stoppen, neu starten. */
    var canControlTxAdminLive: Boolean = false,
    /** Restart-Plan ändern. */
    var canManageTxAdminScheduleLive: Boolean = false,
    /** Resource-Liste mit Status ansehen. */
    var canViewTxAdminResourcesLive: Boolean = false,
    /** Live-Konsole mitlesen. */
    var canViewTxAdminConsoleLive: Boolean = false,
    /** Befehle in die Live-Konsole eingeben — beliebige Codeausführung, jeder Befehl wird protokolliert. */
    var canUseTxAdminConsoleLive: Boolean = false,
    /** txAdmin-Logs (System, Aktionen, Server-Log) und Panel-Protokoll ansehen. */
    var canViewTxAdminLogsLive: Boolean = false,
    /**
     * Bereich „Configs" je Art des Servers: alle `.cfg` sehen und bearbeiten (auch `secrets.cfg`), neue anlegen,
     * Zugriff je Datei vergeben, zurückrollen. Vergibt nur ein Admin. Siehe `docs/handbook/txadmin.md`.
     */
    var canManageTxAdminConfigsTest: Boolean = false,
    var canManageTxAdminConfigsLive: Boolean = false,

    // Wartungsmodus
    var canManageMaintenance: Boolean = false,

    // Dashboard: Quick Links pflegen (global oder je Tool-Gruppe)
    var canManageQuickLinks: Boolean = false,

    // Twitch-Notify
    var canManageTwitchConfig: Boolean = false,
    var canManageTwitchStreamers: Boolean = false,

    // Fraktionsverwaltung
    var canViewFactions: Boolean = false,
    var canManageFactions: Boolean = false,

    // Discord-Community & Logs (Begrüßung/Verifizierung/Rollenvergabe bzw. Discord-Logs)
    var canManageDiscordCommunity: Boolean = false,
    var canManageDiscordLogs: Boolean = false,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    /** Granted rights of script modules (keys of `PanelPermission.forModule`), table `module_permission`. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "module_permission", joinColumns = [JoinColumn(name = "web_user_permissions_id")])
    @Column(name = "permission_key", length = 64, nullable = false)
    @BatchSize(size = 50)
    var moduleRights: MutableSet<String> = mutableSetOf()

    /** Set by [grantAll] on the effective copy of an administrator: every module right counts as granted. Never stored. */
    @Transient
    var allRights: Boolean = false

    /** Whether the right [key] is granted: a core column or a right of a script module. Unknown key = false. */
    fun has(key: String): Boolean {
        COLUMNS[key]?.let { return it.get(this) as Boolean }
        return allRights || key in moduleRights
    }

    fun grantAll() {
        BOOLEAN_COLUMNS.forEach { it.setter.call(this, true) }
        allRights = true
    }

    /**
     * Kopiert alle Boolean-Permissions von einem anderen WebUserPermissions-Objekt.
     * Nutzt Kotlin Reflection, um alle Boolean-Properties automatisch zu kopieren.
     */
    fun copyFrom(source: WebUserPermissions) {
        BOOLEAN_COLUMNS.forEach { prop ->
            val value = prop.getter.call(source) as? Boolean ?: false
            prop.setter.call(this, value)
        }
        // Mutate the set in place: on a managed entity it is Hibernate's collection.
        if (moduleRights !== source.moduleRights) {
            moduleRights.retainAll(source.moduleRights)
            moduleRights.addAll(source.moduleRights)
        }
    }

    private companion object {
        /** Boolean columns (core rights); [allRights] is no column and never copied. */
        val BOOLEAN_COLUMNS: List<KMutableProperty<*>> = WebUserPermissions::class.memberProperties
            .filterIsInstance<KMutableProperty<*>>()
            .filter { it.returnType.classifier == Boolean::class && it.name != "id" && it.name != "allRights" }

        val COLUMNS: Map<String, KProperty1<WebUserPermissions, *>> = WebUserPermissions::class.memberProperties
            .filter { it.returnType.classifier == Boolean::class && it.name != "allRights" }
            .associateBy { it.name }
    }
}