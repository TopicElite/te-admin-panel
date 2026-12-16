package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordLogEventSetting
import org.springframework.data.jpa.repository.JpaRepository

interface DiscordLogEventSettingRepository : JpaRepository<DiscordLogEventSetting, Long> {

    fun findByEventKey(eventKey: String): DiscordLogEventSetting?
}
