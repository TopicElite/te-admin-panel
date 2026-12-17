package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import java.time.LocalDateTime

interface SupportWeeklyRecordRepository : CrudRepository<SupportWeeklyRecord, Long> {

    fun findByWebUserOrderByWeekStartDesc(webUser: WebUser): List<SupportWeeklyRecord>

    fun findByWebUserAndWeekStartLessThanEqualAndWeekEndGreaterThan(
        webUser: WebUser,
        weekStart: LocalDateTime,
        weekEnd: LocalDateTime
    ): List<SupportWeeklyRecord>

    /**
     * All records of a calendar week in **one** query, for the Monday rollover, which would otherwise look
     * up each web user twice (N+1 over the whole team).
     */
    fun findByWeekStart(weekStart: LocalDateTime): List<SupportWeeklyRecord>

    /**
     * All records whose week overlaps `[from, to)`, **one** query for all users. Used for the remarks of
     * a month and as an approximate source of ticket messages from before `TicketMessageDailyCount`.
     */
    fun findByWeekStartLessThanAndWeekEndGreaterThan(to: LocalDateTime, from: LocalDateTime): List<SupportWeeklyRecord>

    @Query("SELECT DISTINCT r.weekStart FROM SupportWeeklyRecord r ORDER BY r.weekStart DESC")
    fun findDistinctWeekStarts(): List<LocalDateTime>

}
