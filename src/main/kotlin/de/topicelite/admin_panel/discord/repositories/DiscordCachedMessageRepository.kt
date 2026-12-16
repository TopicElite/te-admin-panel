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
     * Aufbewahrungsfrist: löscht alles vor [cutoff] in **einem** DELETE. Bewusst als JPQL statt
     * abgeleiteter Löschmethode — die würde jede Zeile erst laden und einzeln löschen.
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM DiscordCachedMessage m WHERE m.createdAt < :cutoff")
    fun deleteByCreatedAtBefore(@Param("cutoff") cutoff: LocalDateTime): Int
}
