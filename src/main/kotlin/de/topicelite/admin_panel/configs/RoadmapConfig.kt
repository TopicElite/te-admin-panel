package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.entities.PlaneDeployStage
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.services.plane.PlaneMappingService
import de.topicelite.admin_panel.settings.RoadmapSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Roadmap mirror of the Plane tickets, read live from the settings ([RoadmapSettings]) and the Plane
 * mappings. The section hangs on the state **name**, not its group, because e.g. "testing" and "in
 * progress" share a group; an unmapped state falls back to its group ([groupFallback]).
 */
@Component
class RoadmapConfig(
    private val settings: SettingsService,
    private val mappings: PlaneMappingService,
) {
    val areas: List<String> get() = settings.find(RoadmapSettings.AREAS).orEmpty()

    val candidateLabels: List<String> get() = settings.find(RoadmapSettings.CANDIDATE_LABELS).orEmpty()

    val stateSections: Map<String, RoadmapSection>
        get() = mappings.current().states.mapNotNull { s -> s.roadmapSection?.let { s.stateName to it } }.toMap()

    /** The state that means "live" (deploy stage LIVE of the Plane mappings); `null` = none. */
    val liveState: String? get() = mappings.current().deployStages[PlaneDeployStage.LIVE]

    /** A section change of a published item rewrites post and `roadmap.json` after [autoPublishDelaySeconds]. */
    val autoPublish: Boolean get() = settings.get(RoadmapSettings.AUTO_PUBLISH)

    val autoPublishDelaySeconds: Long = AUTO_PUBLISH_DELAY_SECONDS

    /** The existing roadmap post (`sent_embed`) that "Roadmap aktualisieren" edits. 0 = none. */
    val sentEmbedId: Long get() = settings.get(RoadmapSettings.SENT_EMBED_ID).toLong()

    val postIntro: String get() = settings.text(RoadmapSettings.POST_INTRO)

    /** Empty = signature with the community name ([de.topicelite.admin_panel.branding.Branding.teamSignature]). */
    val postGreeting: String get() = settings.text(RoadmapSettings.POST_GREETING)

    fun groupFallback(group: String?): RoadmapSection = when (group) {
        "started" -> RoadmapSection.IN_PROGRESS
        "completed" -> RoadmapSection.RELEASE_PLANNED
        "cancelled" -> RoadmapSection.REMOVED
        else -> RoadmapSection.PLANNING
    }

    private companion object {
        const val AUTO_PUBLISH_DELAY_SECONDS = 120L
    }
}
