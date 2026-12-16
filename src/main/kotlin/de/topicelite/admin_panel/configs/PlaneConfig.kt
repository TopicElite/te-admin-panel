package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.entities.PlaneDeployStage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.services.plane.PlaneMappingService
import de.topicelite.admin_panel.settings.PlaneSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Plane integration, read live from the settings ([PlaneSettings]), the module switch `plane` and the
 * mappings of [PlaneMappingService]. Nothing here is fixed to one Plane instance.
 */
@Component
class PlaneConfig(
    private val settings: SettingsService,
    private val modules: ModuleService,
    private val mappings: PlaneMappingService,
) {
    /** The states the deploy feedback sets; `null` = not mapped, the panel then only comments. */
    data class DeployStates(
        val testing: String?,
        val testDone: String?,
        val deployOpen: String?,
        val deployed: String?,
        val live: String?,
    )

    val baseUrl: String get() = settings.text(PlaneSettings.BASE_URL).trimEnd('/')

    /** Links for people; falls back to the API address. */
    val publicUrl: String get() = settings.text(PlaneSettings.PUBLIC_URL).trimEnd('/').ifBlank { baseUrl }

    val apiToken: String get() = settings.text(PlaneSettings.API_TOKEN)

    val workspaceSlug: String get() = settings.text(PlaneSettings.WORKSPACE)

    /** Empty = the webhook endpoint accepts nothing. */
    val webhookSecret: String get() = settings.text(PlaneSettings.WEBHOOK_SECRET)

    val bugLabelName: String get() = settings.text(PlaneSettings.BUG_LABEL)

    val ticketLabelName: String get() = settings.text(PlaneSettings.TICKET_LABEL)

    /** `external_source` of handed-over tickets, `external_id` = ticket number (Plane rejects duplicates with 409). */
    val ticketExternalSource: String get() = TICKET_EXTERNAL_SOURCE

    val provisionUrl: String get() = settings.text(PlaneSettings.PROVISION_URL)

    val provisionSecret: String get() = settings.text(PlaneSettings.PROVISION_SECRET)

    /** Forum tag → project identifier. Without a matching tag no report is created. */
    val projectTags: Map<String, String> get() = mappings.current().forumTags.associate { it.tagName to it.projectIdentifier }

    /** Plane state name → forum tag of the bug thread. */
    val stateTags: Map<String, String>
        get() = mappings.current().states.mapNotNull { s -> s.forumTag?.let { s.stateName to it } }.toMap()

    /** States after which the bug thread is archived. */
    val archiveStates: List<String> get() = mappings.current().states.filter { it.archive }.map { it.stateName }

    /** Projects searched for tickets on a deploy request and given deploy feedback. */
    val deployProjects: List<String> get() = mappings.current().projects.filter { it.deploys }.map { it.identifier }

    val deployStates: DeployStates
        get() = mappings.current().deployStages.let {
            DeployStates(
                testing = it[PlaneDeployStage.TESTING],
                testDone = it[PlaneDeployStage.TEST_DONE],
                deployOpen = it[PlaneDeployStage.DEPLOY_OPEN],
                deployed = it[PlaneDeployStage.DEPLOYED],
                live = it[PlaneDeployStage.LIVE],
            )
        }

    /** Projects for `/plane todo` and the ticket handover: identifier → name. */
    fun todoProjects(): Map<String, String> =
        mappings.current().projects.filter { it.tasks }.sortedBy { it.identifier }.associate { it.identifier to it.name.ifBlank { it.identifier } }

    /** Base of the links to an issue: `<public url>/<workspace>/browse/`. */
    fun browseBase(): String = "$publicUrl/$workspaceSlug/browse/"

    fun apiReady(): Boolean =
        modules.isEnabled(PanelModules.PLANE) && baseUrl.isNotBlank() && workspaceSlug.isNotBlank() && apiToken.isNotBlank()

    /** Accounts are created through the Discord login add-on of Plane. */
    fun provisioningEnabled(): Boolean =
        apiReady() && settings.get(PlaneSettings.PROVISIONING) && provisionUrl.isNotBlank() && provisionSecret.isNotBlank()

    /** The tags the bot manages on a bug thread; only these are replaced on a state change. */
    fun managedTagNames(): Set<String> = stateTags.values.toSet()

    /** Bug reports also need forum tags; the forum itself is a channel binding (`PLANE_BUG_FORUM`). */
    fun bugForumReady(): Boolean = apiReady() && projectTags.isNotEmpty()

    companion object {
        const val TICKET_EXTERNAL_SOURCE = "te-admin-panel-ticket"
    }
}
