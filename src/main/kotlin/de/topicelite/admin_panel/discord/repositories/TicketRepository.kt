package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.entities.User
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional

interface TicketRepository : JpaRepository<Ticket, Long> {
    fun findByTextChannelId(channelId: Long): Ticket?
    fun findAllByOpenedBy(user: User): List<Ticket>
    fun findAllByStatus(status: TicketStatus): List<Ticket>
    fun findAllByOrderByOpenedAtDesc(): List<Ticket>
    /** Ticket über die Nummer aus dem Kanalnamen (`/tickets/<nummer>`). */
    fun findFirstByNumber(number: Long): Ticket?
    fun findAllByIdIn(ids: Collection<Long>): List<Ticket>

    /** Aktueller Stand der Spalte — das übergebene Ticket kann veraltet sein (`TicketService.openInternThread`). */
    @Query("SELECT t.internalThreadId FROM Ticket t WHERE t.id = :id")
    fun findInternalThreadId(@Param("id") id: Long): Long?

    /**
     * Setzt nur `internalThreadId`. Kein `save(ticket)`: das Ticket kommt oft aus einem anderen
     * Thread und ist veraltet, ein Merge würde z. B. einen inzwischen geänderten Status zurückschreiben.
     */
    @Modifying
    @Transactional
    @Query("UPDATE Ticket t SET t.internalThreadId = :threadId WHERE t.id = :id")
    fun updateInternalThreadId(@Param("id") id: Long, @Param("threadId") threadId: Long?): Int
}
