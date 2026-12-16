package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.texts.CommandTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.modules.PanelModules
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.CommandData
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData

/**
 * The bot's commands and the modules they belong to. [OnReadyListener] registers [forModules] — only the
 * commands of active modules — and registers again when a module in [MODULES] is switched.
 *
 * Limit per application: 5 user and 5 message context menus (now 3 user: "Open in panel", "Discord sanction",
 * "Add note" · 2 message: "Sanction", "Attach to Plane"). Texts and localizations: [CommandTexts].
 */
object SlashCommands {

    /** Modules whose switch changes the command set. */
    val MODULES: Set<String> = setOf(
        PanelModules.VOICE_SUPPORT.key, PanelModules.TICKETS.key, PanelModules.EMBED_BUILDER.key, PanelModules.PLANE.key,
        PanelModules.DISCORD_SANCTIONS.key, PanelModules.NOTES.key,
    )

    /** English base name of the user context menu that links to the member's file in the panel ([CommandListener]). */
    const val USER_IN_PANEL = "Open in panel"

    /** The full set for the active modules; [isEnabled] answers per module key. */
    fun forModules(isEnabled: (String) -> Boolean): List<CommandData> = buildList {
        add(CommandTexts.menu(Command.Type.USER, USER_IN_PANEL, "bot.command.menu.in-panel"))
        add(CommandTexts.slash("help", "bot.command.help.description"))
        if (isEnabled(PanelModules.VOICE_SUPPORT.key)) add(voiceCommand())
        if (isEnabled(PanelModules.TICKETS.key)) add(ticketCommand(withPlane = isEnabled(PanelModules.PLANE.key)))
        if (isEnabled(PanelModules.EMBED_BUILDER.key)) add(templatePostCommand())
        if (isEnabled(PanelModules.PLANE.key)) add(planeCommand())
        if (isEnabled(PanelModules.DISCORD_SANCTIONS.key)) {
            add(DiscordSanctionCommandListener.commandData())
            addAll(DiscordModerationContextListener.commandData().filter {
                it.name != DiscordModerationContextListener.USER_NOTE || isEnabled(PanelModules.NOTES.key)
            })
        }
        if (isEnabled(PanelModules.PLANE.key) && isEnabled(PanelModules.TICKETS.key)) addAll(TicketPlaneListener.commandData())
    }

    private fun voiceCommand(): SlashCommandData = CommandTexts.slash("voice", "bot.command.voice.description")
        .addSubcommands(
            CommandTexts.subcommand("close", "bot.command.voice.close.description"),
            CommandTexts.subcommand("open", "bot.command.voice.open.description"),
        )

    /** Without options: input comes through modals (`TicketCommandModals`), always for the ticket of the channel. */
    private fun ticketCommand(withPlane: Boolean): SlashCommandData = CommandTexts.slash("ticket", "bot.command.ticket.description")
        .addSubcommands(TICKET_SUBCOMMAND_NAMES.map { CommandTexts.subcommand(it, "bot.command.ticket.$it.description", TICKET_GERMAN_NAMES[it].orEmptyMap()) })
        .apply { if (withPlane) addSubcommands(CommandTexts.subcommand("plane", "bot.command.ticket.plane.description")) }

    /** `/ticket` subcommands; descriptions under `bot.command.ticket.<name>.description`. */
    val TICKET_SUBCOMMAND_NAMES = listOf(
        "add", "remove", "claim", "unclaim", "close", "reopen", "closerequest", "delete", "rename", "transfer",
        "internal", "autoclose", "cancelautoclose", "cancelcloserequest",
    )

    /** German names where the English one would read oddly in a German client. */
    private val TICKET_GERMAN_NAMES = mapOf("internal" to "intern")

    private fun String?.orEmptyMap(): Map<PanelLanguage, String> = this?.let { mapOf(PanelLanguage.GERMAN to it) } ?: emptyMap()

    private fun templatePostCommand(): SlashCommandData = CommandTexts.slash("template-post", "bot.command.template-post.description")
        .addOptions(CommandTexts.option(OptionType.STRING, "template", "bot.command.template-post.option.template", required = true, autoComplete = true))

    /** Without options: project, title, priority and screenshots come through the modal of [PlaneCommandListener]. */
    private fun planeCommand(): SlashCommandData = CommandTexts.slash("plane", "bot.command.plane.description")
        .addSubcommands(CommandTexts.subcommand("todo", "bot.command.plane.todo.description"))
}
