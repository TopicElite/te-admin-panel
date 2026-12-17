package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Syncs Discord bans and timeouts with the panel ([DiscordSanctionService.syncAll]) once after
 * startup and every night, so the record also holds sanctions issued before recording existed
 * or while the bot was offline.
 */
@BelongsToModule("discord-sanctions")
@Service
class DiscordSanctionSyncScheduler(
    private val discordGateway: DiscordGateway,
    private val discordSanctionService: DiscordSanctionService,
) : JdaReadyCallback {

    override fun onJdaReady() {
        if (!discordGateway.sendsToDiscord()) return
        // Own thread: the ban list can be long and startup should not wait for it.
        Thread({ discordSanctionService.syncAll() }, "discord-sanction-sync").apply { isDaemon = true }.start()
    }

    @Scheduled(cron = "0 45 4 * * *")
    fun nightly() {
        if (!discordGateway.sendsToDiscord()) return
        discordSanctionService.syncAll()
    }
}
