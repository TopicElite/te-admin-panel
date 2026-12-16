package de.topicelite.admin_panel.discord.texts

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import net.dv8tion.jda.api.interactions.DiscordLocale
import java.util.Locale

/**
 * Texts the bot writes to Discord itself — buttons, modals, short replies — in the **system
 * language** of the panel (`general.language`): the bot talks to the community, not to one team member.
 * Keys start with `bot.` and live in the bundles `i18n/bot.properties` (English) and `i18n/bot_de.properties`.
 *
 * Inject it as `bot` and call `bot.get("bot.<area>.<name>", args…)` with the key written out, so the bundle test finds the key. Code in an
 * `object` takes a `BotTexts` parameter. Message templates the owner edits are a different thing
 * (`DiscordTemplateService`); command names and descriptions use Discord's own localization
 * ([CommandTexts]).
 */
class BotTexts(private val messages: PanelMessages, private val language: () -> Locale) {

    fun get(key: String, vararg args: Any?): String = messages.get(UiMessage(key, *args), language())

    fun get(message: UiMessage): String = messages.get(message, language())

    /** The language texts come in right now. */
    fun locale(): Locale = language()

    /**
     * The same texts in the language of one member's Discord client (German client → German, else English), for
     * ephemeral answers that quote command names: those follow the client ([CommandTexts]).
     */
    fun forClient(locale: DiscordLocale): BotTexts =
        BotTexts(messages) { (PanelLanguage.entries.firstOrNull { it.locale.language == Locale.forLanguageTag(locale.locale).language } ?: PanelLanguage.ENGLISH).locale }

    companion object {
        /** Fixed language, for tests and code without the Spring context. */
        fun fixed(language: PanelLanguage = PanelLanguage.ENGLISH): BotTexts =
            BotTexts(PanelMessages(PanelMessageSource())) { language.locale }
    }
}

@Configuration
class BotTextsConfig {
    @Bean
    fun botTexts(messages: PanelMessages, system: SystemTexts): BotTexts = BotTexts(messages) { system.language().locale }
}
