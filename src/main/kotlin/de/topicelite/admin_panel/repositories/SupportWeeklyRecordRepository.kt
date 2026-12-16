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
     * Alle Records einer Kalenderwoche in **einer** Query — für den Montags-Rollover, der sonst
     * pro WebUser zweimal einzeln nachschlägt (N+1 über den gesamten Team-Bestand).
     */
    fun findByWeekStart(weekStart: LocalDateTime): List<SupportWeeklyRecord>

    /**
     * Alle Records, deren Woche den Zeitraum `[from, to)` schneidet — **eine** Query für alle User.
     * Genutzt für die Bemerkungen eines Monats und als Näherungs-Quelle für Ticket-Nachrichten
     * aus der Zeit vor dem `TicketMessageDailyCount`.
     */
    fun findByWeekStartLessThanAndWeekEndGreaterThan(to: LocalDateTime, from: LocalDateTime): List<SupportWeeklyRecord>

    @Query("SELECT DISTINCT r.weekStart FROM SupportWeeklyRecord r ORDER BY r.weekStart DESC")
    fun findDistinctWeekStarts(): List<LocalDateTime>

}
