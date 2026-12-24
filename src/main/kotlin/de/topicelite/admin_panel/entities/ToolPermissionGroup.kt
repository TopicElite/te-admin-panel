package de.topicelite.admin_panel.entities

import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import org.hibernate.annotations.BatchSize
import kotlin.reflect.KMutableProperty
import kotlin.reflect.full.memberProperties
import jakarta.persistence.GenerationType

@Entity
@Table(name = "tool_permission_groups")
data class ToolPermissionGroup(
    @Column(nullable = false)
    var name: String = "",

    @Column(nullable = false)
    var color: String = "#818cf8",

    // ── User management ──────────────────────────────────────────────
    var canViewUser: Boolean = false,
    var canViewUserSanctionsActivity: Boolean = false,

    // ── User sanctions ───────────────────────────────────────────────
    var canWarn: Boolean = false,
    var canRevokeWarn: Boolean = false,
    var canTempBan: Boolean = false,
    var canRevokeTempBan: Boolean = false,
    var canBan: Boolean = false,
    var canRevokeBan: Boolean = false,
    var canMassRevokeBan: Boolean = false,
    var canImportData: Boolean = false,
    var canDiscordTimeout: Boolean = false,
    var canRevokeDiscordTimeout: Boolean = false,
    var canDiscordBan: Boolean = false,
    var canRevokeDiscordBan: Boolean = false,

    // ── Whitelist ────────────────────────────────────────────────────
    var canWhitelist: Boolean = false,
    var canRevokeWhitelist: Boolean = false,

    // ── User notes ───────────────────────────────────────────────────
    var canCreateUserNotes: Boolean = false,
    var canEditUserNotes: Boolean = false,
    var canDeleteUserNotes: Boolean = false,
    var canViewAndCreateAnalyzeNotes: Boolean = false,
    var canEditAnalyzeNotes: Boolean = false,
    var canDeleteAnalyzeNotes: Boolean = false,

    // ── Observation & analysis ───────────────────────────────────────
    var canChangeObservation: Boolean = false,
    var canChangeObservationAnalyse: Boolean = false,

    // ── Template management ──────────────────────────────────────────
    var canCreateAndEditTemplates: Boolean = false,
    var canDeleteTemplates: Boolean = false,

    // ── FiveM ────────────────────────────────────────────────────────
    var canViewFiveMPlayerActivity: Boolean = false,
    var canViewFiveMCharacterDetails: Boolean = false,
    var canChangeNameForFiveMCharacter: Boolean = false,
    var canChangeBirthdateForFiveMCharacter: Boolean = false,
    var canChangeLicenseForFiveMCharacter: Boolean = false,
    var canChangeJobForFiveMCharacter: Boolean = false,
    var canRemoveItemForFiveMCharacter: Boolean = false,
    var canChangePhoneNumberForFiveMCharacter: Boolean = false,
    var canGiveBundleToFiveMCharacter: Boolean = false,
    var canTriggerAnticheatMedia: Boolean = false,
    var canKickFiveMPlayer: Boolean = false,
    var canStoreFiveMVehicle: Boolean = false,
    var canChangePlateForFiveMVehicle: Boolean = false,
    var canDeleteFiveMVehicle: Boolean = false,
    var canViewFiveMStashes: Boolean = false,
    var canRemoveItemFromFiveMStash: Boolean = false,
    var canViewFiveMPhoneApps: Boolean = false,
    var canEditFiveMPhoneApps: Boolean = false,
    var canManageGrafana: Boolean = false,
    var canDeleteFiveMCharacter: Boolean = false,
    var canManageCharSlots: Boolean = false,

    // ── Team management ──────────────────────────────────────────────
    var canViewWebUser: Boolean = false,
    var canBlockWebUser: Boolean = false,
    var canManageIcRights: Boolean = false,
    var canEditWebUserProfile: Boolean = false,
    var canChangePermission: Boolean = false,
    var canViewSupportActivity: Boolean = false,
    var canEditSupportActivity: Boolean = false,
    var canViewSupportRatings: Boolean = false,
    var canDeleteSupportRatings: Boolean = false,
    var canViewIngameReports: Boolean = false,
    var canBlockReports: Boolean = false,
    var canViewTicketTranscripts: Boolean = false,
    var canViewTickets: Boolean = false,
    var canManageFivemRights: Boolean = false,
    var canManageICMenuRights: Boolean = false,

    // ── Security ────────────────────────────────────────────────────
    var canViewSecurityConfig: Boolean = false,
    var canEditSecurityConfig: Boolean = false,
    var canRunCheaterStatsChecks: Boolean = false,
    var canViewSecurityWhitelist: Boolean = false,
    var canEditSecurityWhitelist: Boolean = false,

    // ── LiveMap ─────────────────────────────────────────────────────
    var canViewLiveMap: Boolean = false,

    // ── Ticket system ────────────────────────────────────────────────
    var canManageTicketConfig: Boolean = false,

    // ── Deploy workflow ──────────────────────────────────────────────
    var canCreateDeployRequest: Boolean = false,
    var canManageDeployRequests: Boolean = false,
    var canTransferDeployRequestsTest: Boolean = false,
    var canTransferDeployRequestsLive: Boolean = false,
    var canUseApiTokens: Boolean = false,

    // ── Embed builder ────────────────────────────────────────────────
    var canUseEmbedBuilder: Boolean = false,
    var canManageEmbedTemplates: Boolean = false,
    var canManageEmbedPermissions: Boolean = false,

    // ── Item/shop management ─────────────────────────────────────────
    var canManageItems: Boolean = false,
    var canManageShops: Boolean = false,
    var canManageCrafting: Boolean = false,
    var canEditItemRawLua: Boolean = false,


    // ── Test server ──────────────────────────────────────────────────
    var canRestartTestServer: Boolean = false,

    // ── txAdmin (one set per server kind) ────────────────────────────
    var canControlTxAdminTest: Boolean = false,
    var canManageTxAdminScheduleTest: Boolean = false,
    var canViewTxAdminResourcesTest: Boolean = false,
    var canManageTxAdminResourcesTest: Boolean = false,
    var canViewTxAdminConsoleTest: Boolean = false,
    var canUseTxAdminConsoleTest: Boolean = false,
    var canViewTxAdminLogsTest: Boolean = false,
    var canControlTxAdminLive: Boolean = false,
    var canManageTxAdminScheduleLive: Boolean = false,
    var canViewTxAdminResourcesLive: Boolean = false,
    var canViewTxAdminConsoleLive: Boolean = false,
    var canUseTxAdminConsoleLive: Boolean = false,
    var canViewTxAdminLogsLive: Boolean = false,
    var canManageTxAdminConfigsTest: Boolean = false,
    var canManageTxAdminConfigsLive: Boolean = false,

    // ── One-click updates ────────────────────────────────────────────
    var canUpdateResourcesTest: Boolean = false,
    var canUpdateResourcesLive: Boolean = false,

    // ── Maintenance mode ─────────────────────────────────────────────
    var canManageMaintenance: Boolean = false,

    // ── Dashboard ────────────────────────────────────────────────────
    var canManageQuickLinks: Boolean = false,

    // ── Twitch-Notify ────────────────────────────────────────────────
    var canManageTwitchConfig: Boolean = false,
    var canManageTwitchStreamers: Boolean = false,

    // ── Faction management ───────────────────────────────────────────
    var canViewFactions: Boolean = false,
    var canManageFactions: Boolean = false,

    // ── Discord community & logs ─────────────────────────────────────
    var canManageDiscordCommunity: Boolean = false,
    var canManageDiscordLogs: Boolean = false,

    /** Servers the group applies on ([ServerScoped]); existing groups apply everywhere. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "server_scope", length = 16, nullable = false)
    override var serverScope: ServerScope = ServerScope.ALL,

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "tool_permission_group_server", joinColumns = [JoinColumn(name = "tool_permission_group_id")])
    @Column(name = "game_server_id", nullable = false)
    override var scopeServerIds: MutableSet<Long> = mutableSetOf(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) : ServerScoped {
    /** Rights of script modules this group grants; same table as `WebUserPermissions.moduleRights`, own column. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "module_permission", joinColumns = [JoinColumn(name = "tool_permission_group_id")])
    @Column(name = "permission_key", length = 64, nullable = false)
    @BatchSize(size = 50)
    var moduleRights: MutableSet<String> = mutableSetOf()

    fun applyTo(target: WebUserPermissions) {
        target.moduleRights.addAll(moduleRights)
        val groupProps = this::class.memberProperties
            .filterIsInstance<KMutableProperty<*>>()
            .filter { it.returnType.classifier == Boolean::class }
            .associateBy { it.name }

        target::class.memberProperties
            .filterIsInstance<KMutableProperty<*>>()
            .filter { it.returnType.classifier == Boolean::class }
            .forEach { targetProp ->
                val groupProp = groupProps[targetProp.name] ?: return@forEach
                val groupValue = groupProp.getter.call(this) as? Boolean ?: false
                if (groupValue) targetProp.setter.call(target, true)
            }
    }
}
