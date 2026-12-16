package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.PlaneDeployStage
import de.topicelite.admin_panel.entities.PlaneForumTag
import de.topicelite.admin_panel.entities.PlaneProject
import de.topicelite.admin_panel.entities.PlaneState
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.IntegrationPanel
import de.topicelite.admin_panel.settings.SettingCategory
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.ui.Model
import org.springframework.util.MultiValueMap

/**
 * The mapping tables on Settings → Integrationen → Plane. Projects and states are read from Plane and the
 * tags from the bound bug forum, so they are chosen instead of typed. Stored values that Plane or Discord no
 * longer know stay listed, so a save never drops them silently.
 */
@Component
class PlaneMappingForm(
    private val config: PlaneConfig,
    private val api: PlaneApiService,
    private val mappings: PlaneMappingService,
    private val bindings: DiscordBindingService,
    private val gateway: DiscordGateway,
) : IntegrationPanel {
    private val log = LoggerFactory.getLogger(PlaneMappingForm::class.java)

    override val category = SettingCategory.PLANE

    data class ProjectRow(val identifier: String, val name: String, val tasks: Boolean, val deploys: Boolean)
    data class TagRow(val name: String, val project: String?)
    data class StateRow(val name: String, val group: String, val forumTag: String?, val archive: Boolean, val section: RoadmapSection?)
    data class StageRow(val stage: PlaneDeployStage, val state: String?)

    data class View(
        val error: UiMessage?,
        val forumBound: Boolean,
        val projects: List<ProjectRow>,
        val tags: List<TagRow>,
        val states: List<StateRow>,
        val stages: List<StageRow>,
        val forumTagNames: List<String>,
        val sections: List<RoadmapSection>,
    )

    private data class PlaneData(val projects: Map<String, String>, val states: Map<String, String>, val error: UiMessage?)

    override fun addTo(model: Model) {
        model.addAttribute("planeMapping", view())
    }

    fun view(): View {
        val stored = mappings.current()
        val plane = readPlane()
        val projectNames = plane.projects + stored.projects.filter { it.identifier !in plane.projects }.associate { it.identifier to it.name }
        val tagNames = (forumTagNames() + stored.forumTags.map { it.tagName } + stored.states.mapNotNull { it.forumTag }).distinct().sorted()
        val stateGroups = plane.states + stored.states.filter { it.stateName !in plane.states }.associate { it.stateName to "" } +
            stored.deployStages.values.filter { it !in plane.states }.associateWith { "" }
        return View(
            error = plane.error,
            forumBound = bindings.channel(ChannelBindingEvent.PLANE_BUG_FORUM) != null,
            projects = projectNames.toSortedMap().map { (identifier, name) ->
                val saved = stored.projects.firstOrNull { it.identifier == identifier }
                ProjectRow(identifier, name, saved?.tasks ?: false, saved?.deploys ?: false)
            },
            tags = tagNames.map { tag -> TagRow(tag, stored.forumTags.firstOrNull { it.tagName == tag }?.projectIdentifier) },
            states = stateGroups.entries.sortedWith(compareBy({ GROUP_ORDER.indexOf(it.value) }, { it.key })).map { (name, group) ->
                val saved = stored.states.firstOrNull { it.stateName == name }
                StateRow(name, group, saved?.forumTag, saved?.archive ?: false, saved?.roadmapSection)
            },
            stages = PlaneDeployStage.entries.map { StageRow(it, stored.deployStages[it]) },
            forumTagNames = tagNames,
            sections = RoadmapSection.entries.filter { it != RoadmapSection.RELEASED },
        )
    }

    /**
     * Builds the mappings from the submitted form. Only values that the page offered are taken over; the
     * rest is dropped. Returns the problem for the user or `null` after saving.
     */
    fun save(form: MultiValueMap<String, String>, actor: String): UiMessage? {
        val offered = view()
        val stages = stagesFrom(form, offered)
        if (stages.values.size != stages.values.toSet().size) return UiMessage("plane.mapping.problem.stage-duplicate")
        mappings.replace(PlaneMappings(tagsFrom(form, offered), projectsFrom(form, offered), statesFrom(form, offered), stages), actor)
        return null
    }

    private fun projectsFrom(form: MultiValueMap<String, String>, offered: View): List<PlaneProject> {
        val tasks = form["tasks"].orEmpty().toSet()
        val deploys = form["deploys"].orEmpty().toSet()
        return offered.projects.mapNotNull { p ->
            val forTasks = p.identifier in tasks
            val forDeploys = p.identifier in deploys
            if (forTasks || forDeploys) PlaneProject(p.identifier, p.name.take(MAX_NAME), forTasks, forDeploys) else null
        }
    }

    private fun tagsFrom(form: MultiValueMap<String, String>, offered: View): List<PlaneForumTag> {
        val projectIds = offered.projects.map { it.identifier }.toSet()
        return offered.tags.mapNotNull { t ->
            form.getFirst("tag.${t.name}")?.takeIf { it in projectIds }?.let { PlaneForumTag(t.name, it) }
        }
    }

    private fun statesFrom(form: MultiValueMap<String, String>, offered: View): List<PlaneState> {
        val tagNames = offered.forumTagNames.toSet()
        val archive = form["archive"].orEmpty().toSet()
        return offered.states.map { s ->
            PlaneState(
                stateName = s.name,
                forumTag = form.getFirst("stateTag.${s.name}")?.takeIf { it in tagNames },
                archive = s.name in archive,
                roadmapSection = form.getFirst("stateSection.${s.name}")?.let { v -> offered.sections.firstOrNull { it.name == v } },
            )
        }
    }

    private fun stagesFrom(form: MultiValueMap<String, String>, offered: View): Map<PlaneDeployStage, String> {
        val stateNames = offered.states.map { it.name }.toSet()
        return PlaneDeployStage.entries.mapNotNull { stage ->
            form.getFirst("stage.${stage.name}")?.takeIf { it in stateNames }?.let { stage to it }
        }.toMap()
    }

    private fun readPlane(): PlaneData {
        if (!config.apiReady()) return PlaneData(emptyMap(), emptyMap(), UiMessage("plane.mapping.problem.not-configured"))
        return try {
            val projects = api.listProjects().filter { it.identifier.isNotBlank() }
            val states = linkedMapOf<String, String>()
            projects.forEach { project -> api.projectStates(project.id).forEach { states.putIfAbsent(it.name, it.group) } }
            PlaneData(projects.associate { it.identifier to it.name.ifBlank { it.identifier } }, states, null)
        } catch (e: Exception) {
            log.warn("Plane projects not readable: {}", e.message)
            PlaneData(emptyMap(), emptyMap(), UiMessage("plane.mapping.problem.unreachable", e.message.orEmpty()))
        }
    }

    private fun forumTagNames(): List<String> {
        val forumId = bindings.channel(ChannelBindingEvent.PLANE_BUG_FORUM) ?: return emptyList()
        return gateway.guild()?.getForumChannelById(forumId)?.availableTags?.map { it.name }.orEmpty()
    }

    private companion object {
        const val MAX_NAME = 255
        val GROUP_ORDER = listOf("triage", "backlog", "unstarted", "started", "completed", "cancelled", "")
    }
}
