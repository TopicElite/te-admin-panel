package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Gleicht Discord-Banns und -Timeouts mit dem Panel ab ([DiscordSanctionService.syncAll]): einmal
 * nach dem Start und jede Nacht. So landen auch Sanktionen in der Akte, die vergeben wurden, bevor es
 * die Protokollierung gab oder während der Bot offline war.
 */
@BelongsToModule("discord-sanctions")
@Service
class DiscordSanctionSyncScheduler(
    private val discordGateway: DiscordGateway,
    private val discordSanctionService: DiscordSanctionService,
) : JdaReadyCallback {

    override fun onJdaReady() {
        if (!discordGateway.sendsToDiscord()) return
        // Eigener Thread: die Bann-Liste kann lang sein, der Start soll nicht darauf warten.
        Thread({ discordSanctionService.syncAll() }, "discord-sanction-sync").apply { isDaemon = true }.start()
    }

    @Scheduled(cron = "0 45 4 * * *")
    fun nightly() {
        if (!discordGateway.sendsToDiscord()) return
        discordSanctionService.syncAll()
    }
}
