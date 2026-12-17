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
    /** Last accepted report of a reporter (cooldown). */
    fun findFirstByReporterDiscordIdAndStatusInOrderByCreatedAtDesc(reporterDiscordId: Long, status: Collection<String>): IngameReport?

    /** Accepted reports of all reporters since [since] (hourly limit). */
    fun countByStatusInAndCreatedAtAfter(status: Collection<String>, since: LocalDateTime): Long

    fun findAllByOrderByCreatedAtDesc(pageable: Pageable): Page<IngameReport>

    fun findAllByStatusOrderByCreatedAtDesc(status: String, pageable: Pageable): Page<IngameReport>

    fun findAllByReporterDiscordIdOrderByCreatedAtDesc(reporterDiscordId: Long, pageable: Pageable): Page<IngameReport>

    fun findByTicketId(ticketId: Long): IngameReport?

    /** Candidates for deleting the images: not deleted yet and older than [before]. */
    fun findAllByImagesDeletedAtIsNullAndCreatedAtBefore(before: LocalDateTime): List<IngameReport>

    /** Accepted reports of a reporter (player file). */
    fun countByReporterDiscordIdAndStatusIn(reporterDiscordId: Long, status: Collection<String>): Long

    /** In how many reports a player was captured without reporting (player file). */
    @Query("SELECT COUNT(DISTINCT p.report.id) FROM IngameReportPlayer p WHERE p.discordId = :discordId AND p.reporter = false")
    fun countInvolving(discordId: Long): Long

    /** Reports in which a player was captured without reporting, newest first ("Reports" tab of the player file). */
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
