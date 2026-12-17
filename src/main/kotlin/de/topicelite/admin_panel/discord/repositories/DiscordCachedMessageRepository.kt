package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordCachedMessage
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

interface DiscordCachedMessageRepository : JpaRepository<DiscordCachedMessage, Long> {

    /**
     * Retention: deletes everything before [cutoff] in **one** DELETE. JPQL on purpose: a derived delete method
     * would load every row and delete it on its own.
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM DiscordCachedMessage m WHERE m.createdAt < :cutoff")
    fun deleteByCreatedAtBefore(@Param("cutoff") cutoff: LocalDateTime): Int
}
