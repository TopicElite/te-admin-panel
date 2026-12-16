package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportBlock
import de.topicelite.admin_panel.entities.IngameReportPlayer
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDateTime

interface IngameReportRepository : JpaRepository<IngameReport, Long> {
    /** Letzter angenommener Report eines Melders (Abklingzeit). */
    fun findFirstByReporterDiscordIdAndStatusInOrderByCreatedAtDesc(reporterDiscordId: Long, status: Collection<String>): IngameReport?

    /** Angenommene Reports aller Melder seit [since] (Stundengrenze). */
    fun countByStatusInAndCreatedAtAfter(status: Collection<String>, since: LocalDateTime): Long

    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): Page<IngameReport>

    fun findAllByStatusOrderByCreatedAtDesc(status: String, pageable: Pageable): Page<IngameReport>

    fun findAllByReporterDiscordIdOrderByCreatedAtDesc(reporterDiscordId: Long, pageable: Pageable): Page<IngameReport>

    fun findByTicketId(ticketId: Long): IngameReport?

    /** Kandidaten für das Löschen der Bilder: noch nicht gelöscht und älter als [before]. */
    fun findAllByImagesDeletedAtIsNullAndCreatedAtBefore(before: LocalDateTime): List<IngameReport>

    /** Angenommene Reports eines Melders (Akte). */
    fun countByReporterDiscordIdAndStatusIn(reporterDiscordId: Long, status: Collection<String>): Long

    /** In wie vielen Reports ein Spieler erfasst wurde, ohne selbst zu melden (Akte). */
    @Query("SELECT COUNT(DISTINCT p.report.id) FROM IngameReportPlayer p WHERE p.discordId = :discordId AND p.reporter = false")
    fun countInvolving(discordId: Long): Long

    /** Reports, in denen ein Spieler erfasst wurde, ohne selbst zu melden — neueste zuerst (Reiter „Reports“ der Akte). */
    @Query(
        "SELECT r FROM IngameReport r WHERE r.id IN " +
            "(SELECT p.report.id FROM IngameReportPlayer p WHERE p.discordId = :discordId AND p.reporter = false) " +
            "ORDER BY r.createdAt DESC",
    )
    fun findInvolving(discordId: Long, pageable: Pageable): List<IngameReport>
}

interface IngameReportPlayerRepository : JpaRepository<IngameReportPlayer, Long> {
    fun findAllByReportId(reportId: Long): List<IngameReportPlayer>
    fun findByReportIdAndServerId(reportId: Long, serverId: Int): IngameReportPlayer?
}

interface IngameReportBlockRepository : JpaRepository<IngameReportBlock, Long> {
    fun findByDiscordId(discordId: Long): IngameReportBlock?
    fun findAllByOrderByBlockedAtDesc(): List<IngameReportBlock>
}
