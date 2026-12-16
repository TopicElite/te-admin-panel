package de.topicelite.admin_panel.i18n

import org.springframework.context.MessageSourceResolvable
import java.io.Serializable

/**
 * A text for the user as message key plus arguments, resolved in the language of the request
 * ([PanelMessages], `#{…}` in templates). Code that finds a problem returns this instead of a finished
 * sentence, so the web layer decides the language. An argument may be a [UiMessage] itself; the message
 * source resolves it first.
 *
 * [fallback] is shown when the key is missing, e.g. the plain setting key for settings without a label.
 *
 * [Serializable], because check results travel as flash attributes through the JDBC session: arguments
 * have to be texts, numbers or [UiMessage]s.
 */
class UiMessage(val key: String, vararg args: Any?, private val fallback: String? = null) : MessageSourceResolvable, Serializable {
    val args: List<Any?> = ArrayList(args.toList())

    override fun getCodes(): Array<String> = arrayOf(key)
    // Spring declares the array elements non-null: a missing argument becomes an empty text
    override fun getArguments(): Array<Any> = args.map { it ?: "" }.toTypedArray()
    override fun getDefaultMessage(): String? = fallback

    override fun equals(other: Any?): Boolean = other is UiMessage && other.key == key && other.args == args
    override fun hashCode(): Int = 31 * key.hashCode() + args.hashCode()
    override fun toString(): String = if (args.isEmpty()) key else "$key$args"
}
