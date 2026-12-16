package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.TxAdminConfigFile
import de.topicelite.admin_panel.entities.TxAdminConfigRevision
import de.topicelite.admin_panel.enums.TxAdminConfigAction
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface TxAdminConfigFileRepository : JpaRepository<TxAdminConfigFile, Long> {
    fun findAllByServerId(serverId: Long): List<TxAdminConfigFile>
    fun findByServerIdAndPath(serverId: Long, path: String): TxAdminConfigFile?
    fun findAllByGroupsId(groupId: Long): List<TxAdminConfigFile>
}

/** Verlaufszeile ohne den (großen) Inhalt — für die Liste auf der Editor-Seite. */
data class TxAdminConfigRevisionSummary(
    val id: Long,
    val action: TxAdminConfigAction,
    val linesAdded: Int,
    val linesRemoved: Int,
    val comment: String,
    val username: String?,
    val createdAt: LocalDateTime,
)

@Repository
interface TxAdminConfigRevisionRepository : JpaRepository<TxAdminConfigRevision, Long> {
    @Query(
        "select new de.topicelite.admin_panel.repositories.TxAdminConfigRevisionSummary(" +
            "r.id, r.action, r.linesAdded, r.linesRemoved, r.comment, u.username, r.createdAt) " +
            "from TxAdminConfigRevision r left join r.createdBy u where r.file.id = :fileId " +
            "order by r.createdAt desc, r.id desc"
    )
    fun summaries(@Param("fileId") fileId: Long, pageable: Pageable): List<TxAdminConfigRevisionSummary>

    fun findFirstByFileIdOrderByCreatedAtDescIdDesc(fileId: Long): TxAdminConfigRevision?

    fun deleteAllByFileId(fileId: Long)

    fun findByIdAndFileId(id: Long, fileId: Long): TxAdminConfigRevision?
}
