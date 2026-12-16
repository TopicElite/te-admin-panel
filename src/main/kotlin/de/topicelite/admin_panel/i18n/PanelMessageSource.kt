package de.topicelite.admin_panel.i18n

import org.springframework.context.support.ReloadableResourceBundleMessageSource
import java.util.Locale

/**
 * The panel's texts from `messages*.properties` (UTF-8). `messages.properties` is English and the fallback
 * for every key; `messages_de.properties` holds German. Never falls back to the JVM's locale, so a server
 * running in German still shows English to an English browser.
 *
 * Script modules bring their own files (`i18n/<module>*.properties`, [ModuleMessages]); they are read after
 * `messages`, so a core key always wins.
 *
 * On top of the usual lookups it lists keys by prefix, for the texts handed to the browser ([forScripts]).
 */
class PanelMessageSource : ReloadableResourceBundleMessageSource() {

    init {
        setBasenames(BASENAME, *ModuleMessages.basenames().toTypedArray())
        setDefaultEncoding(Charsets.UTF_8.name())
        setFallbackToSystemLocale(false)
        // Messages without arguments are returned as written, so an apostrophe needs no escaping there.
        setAlwaysUseMessageFormat(false)
    }

    /** All texts for [locale] whose key starts with [SCRIPT_PREFIX], keys unchanged; the fallback fills gaps. */
    fun forScripts(locale: Locale): Map<String, String> {
        val properties = getMergedProperties(locale).properties ?: return emptyMap()
        return properties.stringPropertyNames().filter { it.startsWith(SCRIPT_PREFIX) || it in SCRIPT_FORMATS }.sorted()
            .associateWith { properties.getProperty(it) }
    }

    companion object {
        const val BASENAME = "classpath:messages"

        /** Keys the browser may use through `TEI18n.t(…)` (`static/js/i18n.js`). */
        const val SCRIPT_PREFIX = "js."

        /** Date patterns the scripts share with the templates, so a date looks the same in both (`TEI18n.date`). */
        val SCRIPT_FORMATS = setOf("format.date", "format.date-time")
    }
}
