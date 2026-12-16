package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.SentEmbed
import de.topicelite.admin_panel.enums.SentEmbedSource
import org.springframework.data.jpa.repository.JpaRepository

interface SentEmbedRepository : JpaRepository<SentEmbed, Long> {

    fun findAllByOrderByCreatedAtDesc(): List<SentEmbed>

    fun findBySourceOrderByCreatedAtDesc(source: SentEmbedSource): List<SentEmbed>

    fun findByChannelId(channelId: Long): List<SentEmbed>

    fun existsByMessageId(messageId: Long): Boolean
}
