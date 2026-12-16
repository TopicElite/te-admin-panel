package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.entities.PlaneDeployStage
import de.topicelite.admin_panel.entities.PlaneDeployStageMapping
import de.topicelite.admin_panel.entities.PlaneForumTag
import de.topicelite.admin_panel.entities.PlaneProject
import de.topicelite.admin_panel.entities.PlaneState
import de.topicelite.admin_panel.repositories.PlaneDeployStageRepository
import de.topicelite.admin_panel.repositories.PlaneForumTagRepository
import de.topicelite.admin_panel.repositories.PlaneProjectRepository
import de.topicelite.admin_panel.repositories.PlaneStateRepository
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Everything the panel maps between Plane and Discord, as one snapshot. */
data class PlaneMappings(
    val forumTags: List<PlaneForumTag> = emptyList(),
    val projects: List<PlaneProject> = emptyList(),
    val states: List<PlaneState> = emptyList(),
    val deployStages: Map<PlaneDeployStage, String> = emptyMap(),
) {
    /** Compact text for the audit log, one table per line. */
    fun summary(): String = listOf(
        "Tags: " + forumTags.sortedBy { it.tagName }.joinToString { "${it.tagName}→${it.projectIdentifier}" },
        StoredText.of("stored.plane.projects") + ": " + projects.sortedBy { it.identifier }.joinToString { p ->
            p.identifier + listOfNotNull(StoredText.of("stored.plane.tasks").takeIf { p.tasks }, "Deploys".takeIf { p.deploys }).joinToString("+", " (", ")")
        },
        "Status: " + states.sortedBy { it.stateName }.joinToString { s ->
            s.stateName + "→" + listOfNotNull(s.forumTag, StoredText.of("stored.plane.archive").takeIf { s.archive }, s.roadmapSection?.name).joinToString("/")
        },
        "Deploy: " + deployStages.entries.sortedBy { it.key }.joinToString { "${it.key.name}→${it.value}" },
    ).joinToString("\n")
}

/**
 * Stores the Plane mappings (tables `plane_forum_tag`, `plane_project`, `plane_state`, `plane_deploy_stage`)
 * and keeps them in memory; every save replaces all four and is written to the audit log.
 */
@Service
class PlaneMappingService(
    private val forumTagRepository: PlaneForumTagRepository,
    private val projectRepository: PlaneProjectRepository,
    private val stateRepository: PlaneStateRepository,
    private val deployStageRepository: PlaneDeployStageRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val entityManager: EntityManager,
) {
    @Volatile private var cached: PlaneMappings? = null

    fun current(): PlaneMappings = cached ?: load().also { cached = it }

    @Transactional
    fun replace(mappings: PlaneMappings, actor: String) {
        val before = current().summary()
        forumTagRepository.deleteAllInBatch()
        projectRepository.deleteAllInBatch()
        stateRepository.deleteAllInBatch()
        deployStageRepository.deleteAllInBatch()
        // The batch delete bypasses the persistence context; rows loaded above would be merged as updates.
        entityManager.flush()
        entityManager.clear()
        forumTagRepository.saveAll(mappings.forumTags)
        projectRepository.saveAll(mappings.projects)
        stateRepository.saveAll(mappings.states.filter { it.forumTag != null || it.archive || it.roadmapSection != null })
        deployStageRepository.saveAll(mappings.deployStages.map { (stage, state) -> PlaneDeployStageMapping(stage, state) })
        cached = null
        val after = current().summary()
        if (after != before) {
            auditRepository.save(PanelAuditEntry(kind = AuditKind.INTEGRATION, subject = AUDIT_SUBJECT, oldValue = before, newValue = after, changedBy = actor))
        }
    }

    private fun load() = PlaneMappings(
        forumTags = forumTagRepository.findAll(),
        projects = projectRepository.findAll(),
        states = stateRepository.findAll(),
        deployStages = deployStageRepository.findAll().associate { it.stage to it.stateName },
    )

    companion object {
        const val AUDIT_SUBJECT = "plane:mappings"
    }
}
