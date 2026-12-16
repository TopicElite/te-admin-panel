package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModule
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.services.HelpCommandService
import de.topicelite.admin_panel.discord.services.TemplatePostCommandService
import de.topicelite.admin_panel.discord.services.TicketCommandModals
import de.topicelite.admin_panel.discord.services.TicketCommandService
import de.topicelite.admin_panel.discord.services.VoiceChannelService
import de.topicelite.admin_panel.discord.services.VoiceSupportDocService
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.CHANNEL_NOT_ACCESSIBLE_TEXT
import de.topicelite.admin_panel.utils.attachedGuildChannel
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.UserContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.commands.Command
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/** Slash commands, buttons and modals of tickets, voice support, `/help` and `/template-post`. */
@BelongsToModule("panel")
@Service
class CommandListener(
    private val mainConfig: MainConfig,
    private val voiceChannelService: VoiceChannelService,
    private val voiceSupportDocService: VoiceSupportDocService,
    private val ticketCommandService: TicketCommandService,
    private val helpCommandService: HelpCommandService,
    private val templatePostCommandService: TemplatePostCommandService,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val modules: ModuleService,
    private val bot: BotTexts,
): ListenerAdapter() {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    /** Serves several modules: each branch answers only while its module is on (`BelongsToModule("panel")`). */
    private fun on(module: PanelModule): Boolean = modules.isEnabled(module)

    override fun onUserContextInteraction(event: UserContextInteractionEvent) {
        if (!discordGateway.sendsToDiscord()) return
        // The other user context menus are answered by DiscordModerationContextListener
        if (event.name != SlashCommands.USER_IN_PANEL) return
        val target = event.target
        event.replyEphemeral(bot.get("bot.menu.in-panel.reply", event.targetMember?.effectiveName ?: target.name, "${mainConfig.domain}/user/${target.id}/view"))
    }

    /** Ticket buttons `<prefix><id>`; the id is a channel or ticket ID depending on the button. */
    private val ticketButtons: List<Pair<String, (ButtonInteractionEvent, Long) -> Unit>> = listOf(
        "ticket_create_" to ticketCommandService::showCreateModal,
        "ticket_close_channel_" to ticketCommandService::handleCloseButton,
        "ticket_claim_channel_" to ticketCommandService::handleClaimButton,
        "ticket_closerequest_confirm_" to ticketCommandService::handleCloseRequestConfirm,
        "ticket_closerequest_reject_" to ticketCommandService::handleCloseRequestReject,
        "ticket_closerequest_cancel_" to ticketCommandService::handleCloseRequestCancel,
        "ticket_reopen_channel_" to ticketCommandService::handleReopenButton,
        "ticket_delete_channel_" to ticketCommandService::handleDeleteButton,
    )

    override fun onButtonInteraction(event: ButtonInteractionEvent) {
        val id = event.componentId
        if (!discordGateway.sendsToDiscord()) return
        if (!on(PanelModules.VOICE_SUPPORT) && (id.startsWith(MOVE_PREFIX) || id.startsWith(VoiceSupportDocService.PREFIX))) return
        if (!on(PanelModules.TICKETS) && id.startsWith("ticket_")) return
        when {
            id.startsWith(MOVE_PREFIX) -> moveIntoChannel(event)
            id.startsWith(VoiceSupportDocService.PREFIX) -> voiceSupportDocService.showModal(event)
            id == "notifyRead" -> deleteNotifyThread(event)
            id.startsWith(TicketCommandModals.APPEAL_PREFIX) -> {
                val discordId = TicketCommandModals.parseAppealId(id) ?: return event.replyEphemeral(bot.get("bot.tickets.invalid-button"))
                ticketCommandService.showAppealModal(event, discordId)
            }
            else -> handleTicketButton(event, id)
        }
    }

    /** `move_into_channel-<member>-<voiceChannel>` from the voice support notice. */
    private fun moveIntoChannel(event: ButtonInteractionEvent) {
        val split = event.componentId.split("-")
        val memberId = DiscordId.parse(split.getOrNull(1))
            ?: return event.replyEphemeral(bot.get("bot.tickets.move.invalid-button"))
        val channelIdLong = split.getOrNull(2)?.toLongOrNull()
            ?: return event.replyEphemeral(bot.get("bot.tickets.move.invalid-button"))
        val member = guild.getMemberById(memberId.value)
            ?: return event.replyEphemeral(bot.get("bot.tickets.move.member-missing"))
        val voiceChannel = guild.getVoiceChannelById(channelIdLong)
            ?: return event.replyEphemeral(bot.get("bot.tickets.move.channel-missing"))
        if (member.voiceState?.channel == null)
            return event.replyEphemeral(bot.get("bot.tickets.move.not-in-voice"))

        guild.moveVoiceMember(member, voiceChannel).queue()
        event.replyEphemeral(bot.get("bot.tickets.move.done", voiceChannel.asMention))
    }

    /** "Gelesen" under a player notice deletes its thread. */
    private fun deleteNotifyThread(event: ButtonInteractionEvent) {
        // Not `event.channel`: for a channel the bot cannot see it is a detached snapshot whose delete() throws.
        val channel = event.attachedGuildChannel() ?: return event.replyEphemeral(CHANNEL_NOT_ACCESSIBLE_TEXT)
        event.reply(bot.get("bot.tickets.notify.deleting", event.member?.asMention.toString(), NOTIFY_DELETE_DELAY_SECONDS)).queue()
        channel.delete().queueAfter(NOTIFY_DELETE_DELAY_SECONDS, TimeUnit.SECONDS)
    }

    private fun handleTicketButton(event: ButtonInteractionEvent, id: String) {
        val (prefix, handler) = ticketButtons.firstOrNull { (prefix, _) -> id.startsWith(prefix) } ?: return
        val targetId = id.removePrefix(prefix).toLongOrNull() ?: return event.replyEphemeral(bot.get("bot.tickets.invalid-button"))
        handler(event, targetId)
    }

    override fun onCommandAutoCompleteInteraction(event: CommandAutoCompleteInteractionEvent) {
        if (!discordGateway.sendsToDiscord()) return
        if (event.name == "template-post" && event.focusedOption.name == "template" && on(PanelModules.EMBED_BUILDER)) {
            templatePostCommandService.handleAutocomplete(event)
        }
    }

    override fun onModalInteraction(event: ModalInteractionEvent) {
        val modalId = event.modalId
        if (!discordGateway.sendsToDiscord()) return
        if (!on(PanelModules.TICKETS) && modalId.startsWith("ticket_")) return
        if (modalId.startsWith(VoiceSupportDocService.PREFIX)) {
            if (!on(PanelModules.VOICE_SUPPORT)) return
            voiceSupportDocService.submit(event)
            return
        }

        // Einspruch gegen eine Sanktion (`ticket_appeal_<discordId>`) — eigenes Präfix, vor `ticket_modal_`
        TicketCommandModals.parseAppealId(modalId)?.let { discordId ->
            ticketCommandService.createAppealTicket(event, discordId)
            return
        }

        // `/ticket`-Unterbefehle (`ticket_cmd_<unterbefehl>_<channelId>`) — vor dem Ticket-Formular
        // geprüft und mit eigenem Präfix, damit `ticket_modal_` sie nie erfasst
        if (modalId.startsWith(TicketCommandModals.PREFIX)) {
            ticketCommandService.handleCommandModal(event)
            return
        }

        if (modalId.startsWith("ticket_modal_")) {
            val categoryId = modalId.removePrefix("ticket_modal_").toLongOrNull()
                ?: return event.replyEphemeral(bot.get("bot.tickets.invalid-modal-id"))
            ticketCommandService.createTicket(event, categoryId)
        }
    }

    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        if (!discordGateway.sendsToDiscord()) return
        if (event.name == "help") {
            helpCommandService.handle(event)
        }
        if (event.name == "voice" && on(PanelModules.VOICE_SUPPORT)) {
            if (event.member?.let { m -> discordBindingService.isTeam(m) } == false) return event.replyEphemeral(bot.get("bot.tickets.voice.not-allowed"))
            voiceChannelService.chooseVoiceChannelCommandFunction(event)
        }
        if (event.name == "ticket" && on(PanelModules.TICKETS)) {
            ticketCommandService.handleSlashCommand(event)
        }
        if (event.name == "template-post" && on(PanelModules.EMBED_BUILDER)) {
            templatePostCommandService.handle(event)
        }
    }

    private companion object {
        const val MOVE_PREFIX = "move_into_channel-"
        const val NOTIFY_DELETE_DELAY_SECONDS = 10L
    }
}
