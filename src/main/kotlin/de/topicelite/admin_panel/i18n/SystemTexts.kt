package de.topicelite.admin_panel.i18n

import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Component

/**
 * Texts in the **system language** (`general.language`), for text that leaves the panel or is read by
 * everyone alike: imported sanction reasons, which Discord, the game and every team member see. Pages
 * use [PanelMessages] (language of the reader) instead, stored texts [StoredText].
 */
@Component
class SystemTexts(
    private val settings: SettingsService,
    private val messages: PanelMessages,
) {
    fun language(): PanelLanguage =
        runCatching { PanelLanguage.fromTag(settings.get(LanguageSettings.DEFAULT_LANGUAGE)) }.getOrNull() ?: PanelLanguage.DEFAULT

    fun get(message: UiMessage): String = messages.get(message, language().locale)

    /** [text] with its [StoredText] tokens in the system language. */
    fun stored(text: String?): String? = StoredText.resolve(text, ::get)
}
