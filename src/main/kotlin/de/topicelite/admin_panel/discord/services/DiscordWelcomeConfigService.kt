package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.entities.DiscordWelcomeConfig
import de.topicelite.admin_panel.discord.repositories.DiscordWelcomeConfigRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Reads/saves the welcome config (singleton). The runtime lives in `DiscordWelcomeService`. */
@Service
class DiscordWelcomeConfigService(
    private val repository: DiscordWelcomeConfigRepository,
) {

    /** findOrCreate: creates the row with defaults on first call. */
    fun get(): DiscordWelcomeConfig = repository.findFirst() ?: repository.save(DiscordWelcomeConfig())

    /** Saves the config; trims texts to column/Discord limits and sets the editor. */
    @Transactional
    fun save(config: DiscordWelcomeConfig, editorName: String): DiscordWelcomeConfig {
        // Always write to the existing singleton row (even for a freshly built object)
        config.id = config.id?.takeIf { repository.existsById(it) } ?: repository.findFirst()?.id
        config.design.normalize()
        // DM = normal message → 2000 characters; farewell = TextDisplay → 4000
        config.dmContent = config.dmContent.trim().take(MAX_DM)
        config.leaveContent = config.leaveContent.trim().take(MAX_LEAVE)
        config.autoRoleIds.remove(0L)
        config.updatedAt = utcNow()
        config.updatedBy = editorName.take(100)
        return repository.save(config)
    }

    companion object {
        const val MAX_DM = 2000
        const val MAX_LEAVE = 4000
    }
}
