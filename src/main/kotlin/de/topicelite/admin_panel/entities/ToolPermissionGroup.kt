package de.topicelite.admin_panel.entities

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

    // ── Benutzer-Verwaltung ──────────────────────────────────────────
    var canViewUser: Boolean = false,
    var canViewUserSanctionsActivity: Boolean = false,

    // ── Benutzer-Sanktion ────────────────────────────────────────────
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

    // ── Benutzer-Notizen ─────────────────────────────────────────────
    var canCreateUserNotes: Boolean = false,
    var canEditUserNotes: Boolean = false,
    var canDeleteUserNotes: Boolean = false,
    var canViewAndCreateAnalyzeNotes: Boolean = false,
    var canEditAnalyzeNotes: Boolean = false,
    var canDeleteAnalyzeNotes: Boolean = false,

    // ── Beobachtung & Analyse ────────────────────────────────────────
    var canChangeObservation: Boolean = false,
    var canChangeObservationAnalyse: Boolean = false,

    // ── Template-Verwaltung ──────────────────────────────────────────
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

    // ── Team-Verwaltung ──────────────────────────────────────────────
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

    // ── Ticket-System ────────────────────────────────────────────────
    var canManageTicketConfig: Boolean = false,

    // ── Deploy-Workflow ──────────────────────────────────────────────
    var canCreateDeployRequest: Boolean = false,
    var canManageDeployRequests: Boolean = false,
    var canTransferDeployRequestsTest: Boolean = false,
    var canTransferDeployRequestsLive: Boolean = false,
    var canUseApiTokens: Boolean = false,

    // ── Embed-Builder ────────────────────────────────────────────────
    var canUseEmbedBuilder: Boolean = false,
    var canManageEmbedTemplates: Boolean = false,
    var canManageEmbedPermissions: Boolean = false,

    // ── Item-/Shop-Verwaltung ────────────────────────────────────────
    var canManageItems: Boolean = false,
    var canManageShops: Boolean = false,
    var canManageCrafting: Boolean = false,
    var canEditItemRawLua: Boolean = false,


    // ── Testserver ───────────────────────────────────────────────────
    var canRestartTestServer: Boolean = false,

    // ── txAdmin (je Server-Art ein Satz) ───────────────────────────────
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

    // ── Wartungsmodus ────────────────────────────────────────────────
    var canManageMaintenance: Boolean = false,

    // ── Dashboard ────────────────────────────────────────────────────
    var canManageQuickLinks: Boolean = false,

    // ── Twitch-Notify ────────────────────────────────────────────────
    var canManageTwitchConfig: Boolean = false,
    var canManageTwitchStreamers: Boolean = false,

    // ── Fraktionsverwaltung ──────────────────────────────────────────
    var canViewFactions: Boolean = false,
    var canManageFactions: Boolean = false,

    // ── Discord-Community & Logs ─────────────────────────────────────
    var canManageDiscordCommunity: Boolean = false,
    var canManageDiscordLogs: Boolean = false,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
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
