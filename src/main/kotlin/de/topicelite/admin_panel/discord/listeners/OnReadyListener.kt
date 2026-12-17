package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.VoiceChannelService
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service

/**
 * After every connection: registers the commands of the active modules ([SlashCommands]) and checks the
 * voice-support channels. Registers again when "This instance sends to Discord" or a module with commands
 * is switched.
 */
@BelongsToModule("panel")
@Service
class OnReadyListener(
    private val voiceChannelService: VoiceChannelService,
    private val discordGateway: DiscordGateway,
    private val modules: ModuleService,
): ListenerAdapter(), JdaReadyCallback {

    val logger = logger()

    override fun onJdaReady() {
        logger.info("Bot is ready. Create Commands and starting Checks...")
        syncCommands()
        if (modules.isEnabled(PanelModules.VOICE_SUPPORT)) voiceChannelService.checkVoiceChannels()
        logger.info("All Commands created and Checks finished")
    }

    /** Registers the commands as soon as this instance is switched to sending. */
    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key == DiscordSettings.SENDS_TO_DISCORD.key && discordGateway.isReady()) syncCommands()
    }

    /** A module with commands was switched: the set on the server follows without a restart. */
    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) {
        if (event.key in SlashCommands.MODULES && discordGateway.isReady()) syncCommands()
    }

    private fun syncCommands() {
        // `updateCommands` replaces the application's whole set. When two instances share a bot, only
        // the one that sends to Discord registers.
        if (!discordGateway.sendsToDiscord()) {
            logger.info("Discord commands NOT registered: this instance does not send to Discord " +
                "(Settings -> Discord) - the command set on the server stays unchanged")
            return
        }
        // Always the full set of active modules: a partial set would delete commands.
        discordGateway.requireGuild().updateCommands()
            .addCommands(SlashCommands.forModules { modules.isEnabled(it) })
            .queue(
                { logger.info("Discord commands registered: ${it.size}") },
                { logger.error("Discord commands could not be registered", it) }
            )
    }
}
