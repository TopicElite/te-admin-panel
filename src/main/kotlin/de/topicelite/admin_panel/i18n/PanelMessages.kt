package de.topicelite.admin_panel.i18n

import org.springframework.context.MessageSourceResolvable
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.stereotype.Component
import java.util.Locale

/**
 * Texts in the language of the current request (`LocaleContextHolder`, filled by [PanelLocaleResolver]).
 * For controllers that put a sentence into a flash attribute, and for templates as `@panelMessages.get(…)`
 * when a value is a [UiMessage]. Outside a request (jobs, start-up) the locale is the JVM's; log lines stay
 * English and do not use this.
 *
 * Arguments are resolved first: a [MessageSourceResolvable] becomes its text, a collection becomes its
 * texts joined by ", " (e.g. the names of several modules).
 */
@Component
class PanelMessages(private val source: PanelMessageSource) {

    fun get(key: String, vararg args: Any?): String = get(UiMessage(key, *args))

    fun get(message: MessageSourceResolvable): String = get(message, LocaleContextHolder.getLocale())

    fun get(message: MessageSourceResolvable, locale: Locale): String {
        val code = message.codes?.firstOrNull() ?: return message.defaultMessage.orEmpty()
        val args = message.arguments?.map { resolve(it, locale) ?: "" }?.toTypedArray<Any>()
        return source.getMessage(code, args, message.defaultMessage ?: "??$code??", locale)!!
    }

    /** A text from the database in the language of the request: tokens and known older German texts translated ([StoredText]). */
    fun stored(text: String?): String? = StoredText.resolve(text) { get(it) }

    /**
     * The texts for the browser ([PanelMessageSource.forScripts]) as one JSON object. `head-common` puts it
     * into `<meta name="te-i18n">`, where `static/js/i18n.js` reads it; no inline script needed.
     */
    fun scriptJson(locale: Locale): String =
        source.forScripts(locale).entries.joinToString(",", "{", "}") { (key, text) -> jsonString(key) + ":" + jsonString(text) }

    private fun jsonString(text: String): String = buildString {
        append('"')
        text.forEach { c ->
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }

    private fun resolve(argument: Any?, locale: Locale): Any? = when (argument) {
        is MessageSourceResolvable -> get(argument, locale)
        is Collection<*> -> argument.joinToString(", ") { resolve(it, locale).toString() }
        else -> argument
    }
}
