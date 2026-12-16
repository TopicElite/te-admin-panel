package de.topicelite.admin_panel.twitch.repositories

import de.topicelite.admin_panel.twitch.entities.TwitchNotifyConfig
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface TwitchNotifyConfigRepository : JpaRepository<TwitchNotifyConfig, Long> {

    @Query("SELECT c FROM TwitchNotifyConfig c ORDER BY c.id ASC LIMIT 1")
    fun findFirst(): TwitchNotifyConfig?
}
