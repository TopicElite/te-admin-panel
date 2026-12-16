package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import org.springframework.stereotype.Service

/**
 * `/help`: ephemeral overview of the commands; head from the template `HELP`, the list from `bot.help.*`. The list
 * is in the language of the member's Discord client, because the command names it quotes are localized that way.
 */
@Service
class HelpCommandService(
    private val mainConfig: MainConfig,
    private val templates: DiscordTemplateService,
    private val botTexts: BotTexts,
) {

    fun handle(event: SlashCommandInteractionEvent) {
        val bot = botTexts.forClient(event.userLocale)
        val components = mutableListOf<ContainerChildComponent>()
        components.addSection(bot.get("bot.help.tickets.heading"), bot.get("bot.help.tickets.body"))
        components.addSection(bot.get("bot.help.voice.heading"), bot.get("bot.help.voice.body"))
        components.addSection(bot.get("bot.help.sanctions.heading"), bot.get("bot.help.sanctions.body"))
        components.add(Separator.createDivider(Separator.Spacing.SMALL))
        components.add(ActionRow.of(Button.link("${mainConfig.domain}/docs/discord", bot.get("bot.help.handbook"))))

        event.reply("")
            .useComponentsV2()
            .setComponents(templates.container(DiscordMessageKind.HELP, extras = components))
            .setEphemeral(true)
            .queue()
    }

    private fun MutableList<ContainerChildComponent>.addSection(heading: String, body: String) {
        add(Separator.createDivider(Separator.Spacing.SMALL))
        add(TextDisplay.of(heading))
        add(TextDisplay.of(body))
    }
}
