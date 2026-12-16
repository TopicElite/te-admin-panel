package de.topicelite.admin_panel.discord.texts

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import net.dv8tion.jda.api.interactions.DiscordLocale
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.CommandData
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData

/**
 * Names and descriptions of the bot's commands with Discord's own localization: the base text is
 * English (Discord shows it to every language without a translation), German comes as a localization, so
 * each member sees the commands in the language of their Discord client — independent of the panel's
 * system language. Keys: `bot.command.<command>[.<subcommand>].description`, options
 * `….option.<name>`, context menus `bot.command.menu.<key>` (a display name, localized too).
 *
 * Command and subcommand names stay fixed identifiers; Discord sends the base name in every interaction,
 * whatever the member's language, so listeners compare against the English base.
 */
object CommandTexts {
    private val source by lazy { PanelMessageSource() }

    /** Languages besides the English base, with the Discord locales they cover. */
    private val LOCALIZED = mapOf(PanelLanguage.GERMAN to listOf(DiscordLocale.GERMAN))

    fun english(key: String): String = source.getMessage(key, null, PanelLanguage.ENGLISH.locale)

    private fun localizations(key: String): Map<DiscordLocale, String> = buildMap {
        LOCALIZED.forEach { (language, locales) ->
            val text = source.getMessage(key, null, language.locale)
            locales.forEach { put(it, text) }
        }
    }

    fun slash(name: String, key: String): SlashCommandData =
        Commands.slash(name, english(key)).setDescriptionLocalizations(localizations(key))

    fun subcommand(name: String, key: String, localizedName: Map<PanelLanguage, String> = emptyMap()): SubcommandData =
        SubcommandData(name, english(key)).setDescriptionLocalizations(localizations(key))
            .apply { nameLocalizations(localizedName).forEach { (locale, text) -> setNameLocalization(locale, text) } }

    fun option(type: OptionType, name: String, key: String, required: Boolean, autoComplete: Boolean = false): OptionData =
        OptionData(type, name, english(key), required, autoComplete).setDescriptionLocalizations(localizations(key))

    /** A context menu; [name] is the English base name the listener compares against. */
    fun menu(type: Command.Type, name: String, key: String): CommandData =
        Commands.context(type, name).setNameLocalizations(localizations(key))

    private fun nameLocalizations(names: Map<PanelLanguage, String>): Map<DiscordLocale, String> = buildMap {
        names.forEach { (language, text) -> LOCALIZED[language]?.forEach { put(it, text) } }
    }
}
