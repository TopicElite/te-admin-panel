package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.EmbedTemplate
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface EmbedTemplateRepository : JpaRepository<EmbedTemplate, Long> {
    @Query("SELECT t FROM EmbedTemplate t WHERE t.channelId = :channelId OR t.channelId IS NULL ORDER BY CASE WHEN t.channelId IS NULL THEN 1 ELSE 0 END ASC, t.name ASC")
    fun findByChannelIdOrGlobal(channelId: Long): List<EmbedTemplate>
    fun findAllByOrderByNameAsc(): List<EmbedTemplate>
    fun findByDiscordCommandEnabledTrueOrderByNameAsc(): List<EmbedTemplate>
}
