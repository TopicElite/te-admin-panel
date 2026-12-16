package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordModerationService
import de.topicelite.admin_panel.discord.services.DiscordSanctionModals
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.texts.CommandTexts
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.UserContextInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.commands.build.CommandData
import net.dv8tion.jda.api.interactions.commands.Command
import org.springframework.stereotype.Component

/**
 * Context menus "Discord sanction", "Add note" (user) and "Sanction" (message,
 * `docs/handbook/discord.md#discord-sanctions`). Hier wird nur geprüft und das Modal geöffnet — die erste
 * Antwort ist immer `replyModal` (3-Sekunden-Regel). Das Absenden (`te_mod_`) läuft über
 * [DiscordSanctionCommandListener] → [DiscordModerationService].
 *
 * Discord erlaubt je App höchstens 5 User- und 5 Nachrichten-Befehle; "Open in panel" (`CommandListener`) counts too.
 */
@BelongsToModule("discord-sanctions")
@Component
class DiscordModerationContextListener(
    private val discordGateway: DiscordGateway,
    private val moderationService: DiscordModerationService,
    private val bot: BotTexts,
) : ListenerAdapter() {

    override fun onUserContextInteraction(event: UserContextInteractionEvent) {
        if (event.name != USER_SANCTION && event.name != USER_NOTE) return
        if (!discordGateway.sendsToDiscord()) return

        val actor = moderationService.resolveActor(event.user.discordId)
            ?: return event.replyEphemeral(bot.get("bot.mod.not-allowed"))
        val target = event.target
        val name = event.targetMember?.effectiveName ?: target.name
        if (target.idLong == event.user.idLong) return event.replyEphemeral(bot.get("bot.mod.not-yourself"))

        if (event.name == USER_NOTE) {
            if (!actor.permissions.canCreateUserNotes) return event.replyEphemeral(bot.get("bot.mod.note.missing-right"))
            event.replyModal(
                DiscordSanctionModals.noteModal(bot, target.discordId, name, actor.permissions.canViewAndCreateAnalyzeNotes)
            ).queue()
            return
        }

        val allowTimeout = actor.permissions.canDiscordTimeout
        val allowBan = actor.permissions.canDiscordBan
        if (!allowTimeout && !allowBan) return event.replyEphemeral(bot.get("bot.mod.missing-sanction-right"))
        if (target.isBot) return event.replyEphemeral(bot.get("bot.mod.no-bots"))
        event.replyModal(DiscordSanctionModals.contextModal(bot, target.discordId, name, allowTimeout, allowBan, null)).queue()
    }

    override fun onMessageContextInteraction(event: MessageContextInteractionEvent) {
        if (event.name != MESSAGE_SANCTION) return
        if (!discordGateway.sendsToDiscord()) return

        val actor = moderationService.resolveActor(event.user.discordId)
            ?: return event.replyEphemeral(bot.get("bot.mod.not-allowed"))
        val allowTimeout = actor.permissions.canDiscordTimeout
        val allowBan = actor.permissions.canDiscordBan
        if (!allowTimeout && !allowBan) return event.replyEphemeral(bot.get("bot.mod.missing-sanction-right"))

        val message = event.target
        if (message.isWebhookMessage || message.author.isBot || message.author.isSystem) {
            return event.replyEphemeral(bot.get("bot.mod.no-bot-messages"))
        }
        val author = message.author
        if (author.idLong == event.user.idLong) return event.replyEphemeral(bot.get("bot.mod.not-yourself"))
        val name = message.member?.effectiveName ?: author.name

        // Inhalt merken (nur Speicher), falls die Nachricht gelöscht wird, solange das Modal offen ist.
        moderationService.rememberMessage(message)
        event.replyModal(DiscordSanctionModals.contextModal(bot, author.discordId, name, allowTimeout, allowBan, message)).queue()
    }

    companion object {
        /** English base names: Discord sends them whatever the member's language ([CommandTexts]). */
        const val USER_SANCTION = "Discord sanction"
        const val USER_NOTE = "Add note"
        const val MESSAGE_SANCTION = "Sanction"

        /** Registriert in `OnReadyListener`. */
        fun commandData(): List<CommandData> = listOf(
            CommandTexts.menu(Command.Type.USER, USER_SANCTION, "bot.command.menu.sanction-user"),
            CommandTexts.menu(Command.Type.USER, USER_NOTE, "bot.command.menu.note"),
            CommandTexts.menu(Command.Type.MESSAGE, MESSAGE_SANCTION, "bot.command.menu.sanction-message"),
        )
    }
}
