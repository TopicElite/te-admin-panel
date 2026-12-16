package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchNotifyConfig
import de.topicelite.admin_panel.twitch.repositories.TwitchNotifyConfigRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Zugriff auf die Singleton-Zeile der Grundkonfiguration. */
@Service
@Transactional
class TwitchNotifyConfigService(
    private val repository: TwitchNotifyConfigRepository,
) {

    fun getConfig(): TwitchNotifyConfig =
        repository.findFirst() ?: repository.save(TwitchNotifyConfig())

    fun save(config: TwitchNotifyConfig): TwitchNotifyConfig = repository.save(config)

    /**
     * Titelprüfung: OR-verknüpft und case-insensitive — ein Treffer reicht.
     * Ist die Whitelist aus oder leer, passt jeder Titel.
     */
    fun titleMatches(title: String, config: TwitchNotifyConfig): Boolean {
        if (!config.titleWhitelistEnabled) return true
        val entries = config.titleWhitelist.filter { it.isNotBlank() }
        if (entries.isEmpty()) return true
        return entries.any { title.contains(it, ignoreCase = true) }
    }
}
