package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.discord.services.DiscordModerationService
import de.topicelite.admin_panel.discord.services.DiscordSanctionModals
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.texts.CommandTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData
import org.springframework.stereotype.Component

/**
 * `/mod timeout|timeout-remove|ban|unban <user>` — dieselben Aktionen wie auf der Nutzerseite,
 * direkt aus Discord. Im Befehl steht nur der User; Grund, Dauer, „Nachrichten löschen“,
 * Bann-Bestätigung und Beweise kommen über ein Modal ([DiscordSanctionModals]).
 *
 * Berechtigt ist, wer die **Panel-Rechte** dafür hat (aktiver WebUser, Gruppe und Admin
 * eingerechnet) — Discord-Rollen spielen keine Rolle. Geprüft wird zweimal: schnell vor
 * `replyModal` (zwei DB-Abfragen) und beim Absenden erneut in [DiscordModerationService].
 *
 * Außerdem Einstieg für **alle** Modals mit Präfix `te_mod_` — auch die der Kontextmenüs
 * ([DiscordModerationContextListener]).
 */
@BelongsToModule("discord-sanctions")
@Component
class DiscordSanctionCommandListener(
    private val discordGateway: DiscordGateway,
    private val moderationService: DiscordModerationService,
    private val bot: BotTexts,
) : ListenerAdapter() {

    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        if (event.name != COMMAND) return
        if (!discordGateway.sendsToDiscord()) return
        val kind = kindOf(event.subcommandName) ?: return

        val actor = moderationService.resolveActor(event.user.discordId)
            ?: return event.replyEphemeral(bot.get("bot.mod.not-allowed"))
        if (!mayUse(actor.permissions, kind)) return event.replyEphemeral(bot.get("bot.mod.missing-right"))

        val target = event.getOption("user")?.asUser ?: return event.replyEphemeral(bot.get("bot.mod.user-missing"))
        if (target.idLong == event.user.idLong) return event.replyEphemeral(bot.get("bot.mod.not-yourself"))
        val name = event.getOption("user")?.asMember?.effectiveName ?: target.name

        // Erste Antwort ist das Modal (3-Sekunden-Regel); ausgeführt wird erst beim Absenden.
        event.replyModal(modalFor(kind, target.discordId, name)).queue()
    }

    private fun kindOf(subcommand: String?): DiscordSanctionModals.Kind? = when (subcommand) {
        SUB_TIMEOUT -> DiscordSanctionModals.Kind.TIMEOUT
        SUB_TIMEOUT_REMOVE -> DiscordSanctionModals.Kind.TIMEOUT_REMOVE
        SUB_BAN -> DiscordSanctionModals.Kind.BAN
        SUB_UNBAN -> DiscordSanctionModals.Kind.UNBAN
        else -> null
    }

    private fun mayUse(permissions: WebUserPermissions, kind: DiscordSanctionModals.Kind): Boolean = when (kind) {
        DiscordSanctionModals.Kind.TIMEOUT -> permissions.canDiscordTimeout
        DiscordSanctionModals.Kind.TIMEOUT_REMOVE -> permissions.canRevokeDiscordTimeout
        DiscordSanctionModals.Kind.BAN -> permissions.canDiscordBan
        else -> permissions.canRevokeDiscordBan
    }

    private fun modalFor(kind: DiscordSanctionModals.Kind, target: DiscordId, name: String) = when (kind) {
        DiscordSanctionModals.Kind.TIMEOUT -> DiscordSanctionModals.timeoutModal(bot, target, name)
        DiscordSanctionModals.Kind.BAN -> DiscordSanctionModals.banModal(bot, target, name)
        else -> DiscordSanctionModals.revokeModal(bot, kind, target, name)
    }

    override fun onModalInteraction(event: ModalInteractionEvent) {
        if (!event.modalId.startsWith(DiscordSanctionModals.PREFIX)) return
        if (!discordGateway.sendsToDiscord()) return
        moderationService.handleModal(event)
    }

    companion object {
        const val COMMAND = "mod"
        const val SUB_TIMEOUT = "timeout"
        const val SUB_TIMEOUT_REMOVE = "timeout-remove"
        const val SUB_BAN = "ban"
        const val SUB_UNBAN = "unban"

        /** Registered by `OnReadyListener`; German clients see German subcommand names. */
        fun commandData(): SlashCommandData {
            val user = CommandTexts.option(OptionType.USER, "user", "bot.command.mod.option.user", required = true)
            fun sub(name: String, key: String, german: String) =
                CommandTexts.subcommand(name, "bot.command.mod.$key.description", mapOf(PanelLanguage.GERMAN to german)).addOptions(user)
            return CommandTexts.slash(COMMAND, "bot.command.mod.description")
                .addSubcommands(
                    sub(SUB_TIMEOUT, "timeout", "timeout"),
                    sub(SUB_TIMEOUT_REMOVE, "timeout-remove", "timeout-aufheben"),
                    sub(SUB_BAN, "ban", "bann"),
                    sub(SUB_UNBAN, "unban", "entbannen"),
                )
        }
    }
}
