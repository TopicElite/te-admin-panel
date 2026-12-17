package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchNotifyConfig
import de.topicelite.admin_panel.twitch.repositories.TwitchNotifyConfigRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Access to the single configuration row. */
@Service
@Transactional
class TwitchNotifyConfigService(
    private val repository: TwitchNotifyConfigRepository,
) {

    fun getConfig(): TwitchNotifyConfig =
        repository.findFirst() ?: repository.save(TwitchNotifyConfig())

    fun save(config: TwitchNotifyConfig): TwitchNotifyConfig = repository.save(config)

    /** Any whitelist entry matches (case-insensitive). With the whitelist off or empty, every title matches. */
    fun titleMatches(title: String, config: TwitchNotifyConfig): Boolean {
        if (!config.titleWhitelistEnabled) return true
        val entries = config.titleWhitelist.filter { it.isNotBlank() }
        if (entries.isEmpty()) return true
        return entries.any { title.contains(it, ignoreCase = true) }
    }
}
