package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.TicketMessageDailyCount
import de.topicelite.admin_panel.entities.WebUser
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.util.Optional

interface TicketMessageDailyCountRepository : JpaRepository<TicketMessageDailyCount, Long> {

    fun findByWebUserAndDate(webUser: WebUser, date: LocalDate): Optional<TicketMessageDailyCount>

    /**
     * Summe je WebUser über `[from, toExclusive)` — **eine** Query für alle User (kein N+1).
     * Rückgabe: Zeilen aus `[webUserId, summe]`.
     */
    @Query(
        """
        SELECT t.webUser.id, SUM(t.messageCount)
        FROM TicketMessageDailyCount t
        WHERE t.date >= :from AND t.date < :toExclusive
        GROUP BY t.webUser.id
        """
    )
    fun sumGroupedByWebUser(from: LocalDate, toExclusive: LocalDate): List<Array<Any>>

    /** Ältester erfasster Tag = ab wann exakte Daten vorliegen (null = Tabelle noch leer). */
    @Query("SELECT MIN(t.date) FROM TicketMessageDailyCount t")
    fun findCutover(): LocalDate?
}
