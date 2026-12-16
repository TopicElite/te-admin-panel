package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.i18n.Translatable
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes

/** Forum tag of the bug forum → Plane project that gets the report. */
@Entity
@Table(name = "plane_forum_tag")
class PlaneForumTag(
    @Id
    @Column(name = "tag_name", length = 100)
    var tagName: String = "",
    @Column(name = "project_identifier", nullable = false, length = 20)
    var projectIdentifier: String = "",
) {
    override fun equals(other: Any?): Boolean = other is PlaneForumTag && other.tagName == tagName
    override fun hashCode(): Int = tagName.hashCode()
}

/** A Plane project the panel uses: for tasks and handed-over tickets, for deploy feedback, or both. */
@Entity
@Table(name = "plane_project")
class PlaneProject(
    @Id
    @Column(length = 20)
    var identifier: String = "",
    @Column(nullable = false)
    var name: String = "",
    @Column(nullable = false)
    var tasks: Boolean = false,
    @Column(nullable = false)
    var deploys: Boolean = false,
) {
    override fun equals(other: Any?): Boolean = other is PlaneProject && other.identifier == identifier
    override fun hashCode(): Int = identifier.hashCode()
}

/**
 * What a Plane state (by name, across projects) means for the panel: the tag of the bug thread, whether the
 * thread is archived, and the section on the roadmap. Unmapped states change nothing.
 */
@Entity
@Table(name = "plane_state")
class PlaneState(
    @Id
    @Column(name = "state_name", length = 100)
    var stateName: String = "",
    @Column(name = "forum_tag", length = 100)
    var forumTag: String? = null,
    @Column(nullable = false)
    var archive: Boolean = false,
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "roadmap_section", length = 32)
    var roadmapSection: RoadmapSection? = null,
) {
    override fun equals(other: Any?): Boolean = other is PlaneState && other.stateName == stateName
    override fun hashCode(): Int = stateName.hashCode()
}

/**
 * The states the deploy feedback sets on linked tickets. Name and hint on the mapping page:
 * `plane.stage.<name>` and `….description`.
 */
enum class PlaneDeployStage : Translatable {
    TESTING,
    TEST_DONE,
    DEPLOY_OPEN,
    DEPLOYED,
    LIVE,
    ;

    override val labelKey: String get() = "plane.stage." + name.lowercase().replace('_', '-')

    val descriptionKey: String get() = "$labelKey.description"
}

@Entity
@Table(name = "plane_deploy_stage")
class PlaneDeployStageMapping(
    @Id
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    var stage: PlaneDeployStage = PlaneDeployStage.TEST_DONE,
    @Column(name = "state_name", nullable = false, length = 100)
    var stateName: String = "",
) {
    override fun equals(other: Any?): Boolean = other is PlaneDeployStageMapping && other.stage == stage
    override fun hashCode(): Int = stage.hashCode()
}
