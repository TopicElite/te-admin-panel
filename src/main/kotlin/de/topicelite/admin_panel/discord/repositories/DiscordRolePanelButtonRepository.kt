package de.topicelite.admin_panel.discord.repositories

import de.topicelite.admin_panel.discord.entities.DiscordRolePanelButton
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface DiscordRolePanelButtonRepository : JpaRepository<DiscordRolePanelButton, Long> {

    /** Button with its panel (LAZY and open-in-view off, otherwise LazyInitializationException in the listener). */
    @Query("SELECT b FROM DiscordRolePanelButton b JOIN FETCH b.panel WHERE b.id = :id")
    fun findWithPanel(@Param("id") id: Long): DiscordRolePanelButton?
}
