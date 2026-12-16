package de.topicelite.admin_panel.i18n

import java.util.Locale

/**
 * Languages of the panel interface. Each has a message file (`messages.properties` = English, the fallback;
 * `messages_<tag>.properties` for the others). A new language = a constant here plus its file; the test
 * `MessageBundleTest` checks that the file has every key.
 */
enum class PanelLanguage(val tag: String) : Translatable {
    ENGLISH("en"),
    GERMAN("de"),
    ;

    val locale: Locale = Locale.forLanguageTag(tag)

    /** The language's own name ("Deutsch", "English"), the same in every language. */
    override val labelKey: String get() = "language.$tag"

    companion object {
        val DEFAULT = ENGLISH
        val tags: List<String> = entries.map { it.tag }

        fun fromTag(tag: String?): PanelLanguage? = entries.find { it.tag == tag?.trim()?.lowercase() }
    }
}
