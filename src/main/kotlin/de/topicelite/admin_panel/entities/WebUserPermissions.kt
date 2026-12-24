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
    /** Mass unban (`/bans/mass-unban`); only effective together with [canRevokeBan]. */
    var canMassRevokeBan: Boolean = false,
    /** Import area (`/import`): txAdmin, Discord, anti-cheat, files. Only an admin grants it. */
    var canImportData: Boolean = false,
    /** Issue a Discord timeout (panel to Discord, `DiscordSanctionService`). */
    var canDiscordTimeout: Boolean = false,
    var canRevokeDiscordTimeout: Boolean = false,
    /** Ban from the Discord server. */
    var canDiscordBan: Boolean = false,
    var canRevokeDiscordBan: Boolean = false,
    var canWhitelist: Boolean = false,
    var canRevokeWhitelist: Boolean = false,
    var canCreateUserNotes: Boolean = false,
    var canEditUserNotes: Boolean = false,
    var canDeleteUserNotes: Boolean = false,
    var canChangeObservation: Boolean = false,
    var canViewUserSanctionsActivity: Boolean = false,
    // Analysis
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
    /** `/support/reports`: view in-game reports with player list and screenshots. */
    var canViewIngameReports: Boolean = false,
    /** Set or lift a player's report ban. */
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
    /** Give a bundle (`te_bundle`) to a character as a refund, online or offline. */
    var canGiveBundleToFiveMCharacter: Boolean = false,
    var canTriggerAnticheatMedia: Boolean = false,
    var canKickFiveMPlayer: Boolean = false,
    var canStoreFiveMVehicle: Boolean = false,
    var canChangePlateForFiveMVehicle: Boolean = false,
    /** Delete a vehicle and everything tied to its plate from the game DB (with SQL backup). */
    var canDeleteFiveMVehicle: Boolean = false,
    /** Search and view stashes (ox_inventory), including faction and company stashes. */
    var canViewFiveMStashes: Boolean = false,
    /** Remove items from a stash; separate from `canRemoveItemForFiveMCharacter`. */
    var canRemoveItemFromFiveMStash: Boolean = false,
    /** View a character's phone apps (LB-Phone: contacts, messages, social, wallet, photos). */
    var canViewFiveMPhoneApps: Boolean = false,
    /** Edit a character's phone apps; offline only, with an SQL backup per change. */
    var canEditFiveMPhoneApps: Boolean = false,
    var canManageGrafana: Boolean = false,
    var canDeleteFiveMCharacter: Boolean = false,
    var canManageCharSlots: Boolean = false,

    // Security
    var canViewSecurityConfig: Boolean = false,
    var canEditSecurityConfig: Boolean = false,
    /**
     * May **trigger** CheaterStats checks. Separate from viewing (`canViewUser`) because every request
     * costs tokens from the purchased quota; stored results stay visible to everyone who may open a user file.
     */
    var canRunCheaterStatsChecks: Boolean = false,
    var canViewSecurityWhitelist: Boolean = false,
    var canEditSecurityWhitelist: Boolean = false,

    // LiveMap
    var canViewLiveMap: Boolean = false,

    // Tickets
    var canManageTicketConfig: Boolean = false,
    var canViewTicketTranscripts: Boolean = false,
    /** Ticket page `/tickets/<number>` (form, Plane link). Also needs the category's role. */
    var canViewTickets: Boolean = false,

    // Deploy-Workflow
    var canCreateDeployRequest: Boolean = false,
    var canManageDeployRequests: Boolean = false,
    var canTransferDeployRequestsTest: Boolean = false,
    var canTransferDeployRequestsLive: Boolean = false,
    /**
     * Create personal API tokens under `/profile/api-tokens` (`/api/v1/…`, Bearer). A token can never do
     * more than its owner: every scope also depends on its own right. Only an admin grants it.
     */
    var canUseApiTokens: Boolean = false,

    // Embed-Builder
    var canUseEmbedBuilder: Boolean = false,
    var canManageEmbedTemplates: Boolean = false,
    var canManageEmbedPermissions: Boolean = false,

    // Item/shop management
    var canManageItems: Boolean = false,
    var canManageShops: Boolean = false,
    var canManageCrafting: Boolean = false,
    /**
     * View and edit an item's raw Lua. The text goes unchecked 1:1 into `ox_inventory/data/items.lua`
     * (e.g. `server.export`), hence separate from `canManageItems`. Without the right an existing value
     * stays unchanged on save.
     *
     * Despite the name it also covers raw Lua of shops and sell shops, the extra Lua of a shop row
     * (`ShopCraftingService`) and raw Lua in script modules (garages): all of it runs in the server Lua state.
     */
    var canEditItemRawLua: Boolean = false,

    // Test server
    var canRestartTestServer: Boolean = false,

    // txAdmin (/fivem/txadmin): one set per server kind (GameServerKind). Resource control exists only for
    // test servers; on live servers resources are handled via the console only. See docs/handbook/txadmin.md
    // ── Test server ──
    /** Start, stop, restart FXServer. */
    var canControlTxAdminTest: Boolean = false,
    /** Change the restart schedule. */
    var canManageTxAdminScheduleTest: Boolean = false,
    /** View the resource list with status. */
    var canViewTxAdminResourcesTest: Boolean = false,
    /** Start/stop/ensure/restart/refresh resources. */
    var canManageTxAdminResourcesTest: Boolean = false,
    /** Read the live console. */
    var canViewTxAdminConsoleTest: Boolean = false,
    /** Type commands into the live console: arbitrary code execution, every command is logged. */
    var canUseTxAdminConsoleTest: Boolean = false,
    /** View txAdmin logs (system, actions, server log) and the panel log. */
    var canViewTxAdminLogsTest: Boolean = false,
    // ── Live server ──
    /** Start, stop, restart FXServer. */
    var canControlTxAdminLive: Boolean = false,
    /** Change the restart schedule. */
    var canManageTxAdminScheduleLive: Boolean = false,
    /** View the resource list with status. */
    var canViewTxAdminResourcesLive: Boolean = false,
    /** Read the live console. */
    var canViewTxAdminConsoleLive: Boolean = false,
    /** Type commands into the live console: arbitrary code execution, every command is logged. */
    var canUseTxAdminConsoleLive: Boolean = false,
    /** View txAdmin logs (system, actions, server log) and the panel log. */
    var canViewTxAdminLogsLive: Boolean = false,
    /**
     * "Configs" area per server kind: view and edit all `.cfg` (including `secrets.cfg`), create new ones,
     * grant access per file, roll back. Only an admin grants it. See `docs/handbook/txadmin.md`.
     */
    var canManageTxAdminConfigsTest: Boolean = false,
    var canManageTxAdminConfigsLive: Boolean = false,

    // One-click updates of the te resources, per server kind; only an admin grants them
    var canUpdateResourcesTest: Boolean = false,
    var canUpdateResourcesLive: Boolean = false,

    // Maintenance mode
    var canManageMaintenance: Boolean = false,

    // Dashboard: manage quick links (global or per tool group)
    var canManageQuickLinks: Boolean = false,

    // Twitch-Notify
    var canManageTwitchConfig: Boolean = false,
    var canManageTwitchStreamers: Boolean = false,

    // Faction management
    var canViewFactions: Boolean = false,
    var canManageFactions: Boolean = false,

    // Discord community & logs (welcome/verification/role assignment, Discord logs)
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

    /** Copies all Boolean rights and the module rights from [source]. */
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