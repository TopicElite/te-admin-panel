package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.entities.DiscordWelcomeConfig
import de.topicelite.admin_panel.discord.repositories.DiscordWelcomeConfigRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Lesen/Speichern der Begrüßungs-Config (Singleton). Die Laufzeit liegt in `DiscordWelcomeService`. */
@Service
class DiscordWelcomeConfigService(
    private val repository: DiscordWelcomeConfigRepository,
) {

    /** findOrCreate — legt beim ersten Aufruf die Zeile mit den Vorgaben an. */
    fun get(): DiscordWelcomeConfig = repository.findFirst() ?: repository.save(DiscordWelcomeConfig())

    /** Speichert die Config; kürzt Texte auf Spalten-/Discord-Limits und setzt den Bearbeiter. */
    @Transactional
    fun save(config: DiscordWelcomeConfig, editorName: String): DiscordWelcomeConfig {
        // Immer auf die bestehende Singleton-Zeile schreiben (auch bei frisch gebautem Objekt)
        config.id = config.id?.takeIf { repository.existsById(it) } ?: repository.findFirst()?.id
        config.design.normalize()
        // DM = normale Nachricht → 2000 Zeichen; Abschied = TextDisplay → 4000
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
