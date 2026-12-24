package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.Length
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

/**
 * Where an update stands. Stored as text without a CHECK: a later state must not need a schema change.
 * [INTERRUPTED] is set at start for an update the panel left half-way (stopped while writing).
 */
enum class ResourceUpdateStatus {
    PLANNED, DOWNLOADING, VERIFIED, BACKED_UP, INSTALLED, WAITING_FOR_RESTART, ACTIVE, FAILED, ROLLED_BACK, INTERRUPTED;

    /** The files are written and wait for the server to load them. */
    val waits: Boolean get() = this == INSTALLED || this == WAITING_FOR_RESTART

    /** Something the person still may take back. */
    val mayRollBack: Boolean get() = this in setOf(INSTALLED, WAITING_FOR_RESTART, ACTIVE, FAILED, INTERRUPTED)
}

/** "now" = refresh and ensure through txAdmin, "next restart" = the files wait for the server's own restart. */
enum class ResourceRestartMode { NOW, NEXT_RESTART }

/**
 * One update of one resource on one server: from the plan to the confirmation by te_bridge, and the way back.
 * [serverId] and the user ids are plain ids with `SET NULL` foreign keys: a deleted server keeps its history.
 */
@Entity
@Table(name = "resource_update")
class ResourceUpdateRun(
    var serverId: Long? = null,
    @Column(length = 60, nullable = false)
    var serverName: String = "",
    @Column(name = "resource_name", length = 100, nullable = false)
    var resource: String = "",
    /** Below the resources folder of the server, as te_bridge reported it or the panel found it. */
    @Column(length = 255)
    var folder: String? = null,
    @Column(length = 64)
    var fromVersion: String? = null,
    @Column(length = 64, nullable = false)
    var toVersion: String = "",
    @Column(length = 100, nullable = false)
    var repo: String = "",
    @Column(length = 100, nullable = false)
    var releaseTag: String = "",
    @Column(length = 64)
    var zipSha256: String? = null,
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var status: ResourceUpdateStatus = ResourceUpdateStatus.PLANNED,
    /** JSON of the file plan with the choice per conflict ([de.topicelite.admin_panel.services.update.ResourceUpdatePlan]). */
    @Column(name = "update_plan", length = Length.LONG32)
    var plan: String? = null,
    @Column(length = 500)
    var backupDir: String? = null,
    /** Where the folder was at the backup; a rollback is refused when the server points elsewhere now. */
    @Column(length = 500)
    var backupLocation: String? = null,
    @Column(name = "update_log", length = Length.LONG32)
    var log: String? = null,
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    var restartMode: ResourceRestartMode? = null,
    /** A live update: the tested update it took the archive and the plan from. */
    var sourceUpdateId: Long? = null,
    var createdById: Long? = null,
    @Column(length = 128)
    var createdByName: String? = null,
    @Column(nullable = false)
    var createdAt: LocalDateTime = utcNow(),
    var finishedAt: LocalDateTime? = null,
    /** When the restart went out; te_bridge has to report the new version within the wait after it. */
    var restartedAt: LocalDateTime? = null,
    var rolledBackById: Long? = null,
    var rolledBackAt: LocalDateTime? = null,
    /** Why a live update went out without a test first (owner only). */
    @Column(length = 500)
    var reason: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is ResourceUpdateRun && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
}

interface ResourceUpdateRunRepository : JpaRepository<ResourceUpdateRun, Long> {
    fun findTop50ByServerIdOrderByCreatedAtDescIdDesc(serverId: Long): List<ResourceUpdateRun>
    fun findAllByStatusIn(statuses: Collection<ResourceUpdateStatus>): List<ResourceUpdateRun>
    fun findFirstByServerIdAndResourceOrderByCreatedAtDescIdDesc(serverId: Long, resource: String): ResourceUpdateRun?
    fun findAllByResourceAndToVersionAndStatus(resource: String, toVersion: String, status: ResourceUpdateStatus): List<ResourceUpdateRun>
}
