package de.topicelite.admin_panel.i18n

import org.springframework.context.MessageSourceResolvable

/** The panel's real texts for tests that check a message the user reads. */
object TestMessages {
    private val messages = PanelMessages(PanelMessageSource())

    fun german(message: MessageSourceResolvable): String = messages.get(message, PanelLanguage.GERMAN.locale)

    fun english(message: MessageSourceResolvable): String = messages.get(message, PanelLanguage.ENGLISH.locale)

    /** The text a failed `SettingKey.parse` shows, in German. */
    fun germanProblem(failure: Throwable?): String =
        german((failure as de.topicelite.admin_panel.settings.InvalidSettingValue).userMessage)
}
