package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.Length
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** One import run with its options, counters and protocol. Never deleted: it is the record of what happened. */
@Entity
@Table(name = "import_batch")
class ImportBatch(
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var source: ImportSource = ImportSource.FILE,
    /** File name, server or guild the data came from. */
    @Column(nullable = false)
    var label: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var status: ImportBatchStatus = ImportBatchStatus.RUNNING,
    @Column(length = Length.LONG32)
    var options: String? = null,
    var total: Int = 0,
    var processed: Int = 0,
    var createdCount: Int = 0,
    var duplicateCount: Int = 0,
    var unmatchedCount: Int = 0,
    var filteredCount: Int = 0,
    var failedCount: Int = 0,
    /** Protocol, one line per notable event (failures, kept entities on undo). */
    @Column(length = Length.LONG32)
    var log: String? = null,
    @ManyToOne(fetch = FetchType.LAZY)
    var createdBy: User? = null,
    @Column(nullable = false)
    var createdAt: LocalDateTime = utcNow(),
    var finishedAt: LocalDateTime? = null,
    @ManyToOne(fetch = FetchType.LAZY)
    var undoneBy: User? = null,
    var undoneAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val percent: Int get() = if (total <= 0) 100 else (processed * 100 / total).coerceIn(0, 100)

    fun appendLog(line: String) {
        val lines = (log.orEmpty().lines().filter { it.isNotBlank() } + line).takeLast(MAX_LOG_LINES)
        log = lines.joinToString("\n")
    }

    override fun equals(other: Any?): Boolean = other is ImportBatch && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "ImportBatch($id, $source, $status)"

    companion object {
        const val MAX_LOG_LINES = 500
    }
}

/**
 * Ledger: one entity a batch created ([ImportEntityKind.IDENTIFIER]: one identifier it added to an
 * existing player, the value in [detail]). "Undo" deletes exactly these; [source] + [externalId] of
 * sanctions detect duplicates in later runs.
 */
@Entity
@Table(name = "import_entry")
class ImportEntry(
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    var batch: ImportBatch? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var source: ImportSource = ImportSource.FILE,
    @Column(length = 191, nullable = false)
    var externalId: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 24, nullable = false)
    var kind: ImportEntityKind = ImportEntityKind.BAN,
    @Column(nullable = false)
    var entityId: Long = 0,
    var detail: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is ImportEntry && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "ImportEntry($id, $kind, $entityId)"
}

/** Saved field mapping of the file import ([FieldMapping] as JSON in [definition]). */
@Entity
@Table(name = "import_mapping")
class ImportMapping(
    @Column(length = 60, nullable = false, unique = true)
    var name: String = "",
    @Column(length = Length.LONG32, nullable = false)
    var definition: String = "",
    var updatedBy: String? = null,
    @Column(nullable = false)
    var updatedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean = other is ImportMapping && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "ImportMapping($name)"
}

/**
 * A txAdmin admin account from `admins.json`: txAdmin names the author of a ban only by this name.
 * Kept in the panel so that live txAdmin events (`UserBanService.saveAPITxAdminBan`) find the author too.
 */
@Entity
@Table(name = "tx_admin_admin")
class TxAdminAdmin(
    @Id
    @Column(length = 64)
    var name: String = "",
    var discordId: Long? = null,
    @Column(nullable = false)
    var updatedAt: LocalDateTime = utcNow(),
) {
    override fun equals(other: Any?): Boolean = other is TxAdminAdmin && other.name == name
    override fun hashCode(): Int = name.hashCode()
    override fun toString(): String = "TxAdminAdmin($name)"
}

interface ImportBatchRepository : JpaRepository<ImportBatch, Long> {
    fun findTop30ByOrderByIdDesc(): List<ImportBatch>
    fun findByStatusIn(statuses: Collection<ImportBatchStatus>): List<ImportBatch>
}

interface ImportEntryRepository : JpaRepository<ImportEntry, Long> {
    @Query("SELECT e.kind, e.externalId FROM ImportEntry e WHERE e.source = :source AND e.kind IN :kinds")
    fun findKeys(@Param("source") source: ImportSource, @Param("kinds") kinds: Collection<ImportEntityKind>): List<Array<Any>>

    fun findByBatchIdOrderByIdDesc(batchId: Long): List<ImportEntry>

    fun countByBatchId(batchId: Long): Long

    @Query("SELECT e.kind, COUNT(e) FROM ImportEntry e WHERE e.batch.id = :batchId GROUP BY e.kind")
    fun countByKind(@Param("batchId") batchId: Long): List<Array<Any>>

    @Modifying
    @Query("DELETE FROM ImportEntry e WHERE e.id IN :ids")
    fun deleteByIds(@Param("ids") ids: Collection<Long>)
}

interface ImportMappingRepository : JpaRepository<ImportMapping, Long> {
    fun findAllByOrderByNameAsc(): List<ImportMapping>
    fun findByName(name: String): ImportMapping?
}

interface TxAdminAdminRepository : JpaRepository<TxAdminAdmin, String> {
    fun findByNameIgnoreCase(name: String): TxAdminAdmin?
}
