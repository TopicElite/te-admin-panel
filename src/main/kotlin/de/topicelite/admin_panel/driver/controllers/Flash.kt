package de.topicelite.admin_panel.driver.controllers

import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import org.springframework.web.servlet.FlashMap
import org.springframework.web.servlet.support.RequestContextUtils
import java.io.Serializable

/** Link after the text of a success banner ([Flash.successLink]); [textKey] is translated when the page renders. */
data class SuccessLink(val path: String, val textKey: String) : Serializable

/**
 * Success messages for the page a handler redirects to, as a flash attribute instead of a `?success…`
 * query parameter: the banner shows once and does not come back on reload or in the browser history.
 *
 * Writes into the output flash map of the current request, so a handler needs no extra
 * `RedirectAttributes` parameter; the `redirect:` view saves the map. Outside a request (unit tests calling a
 * handler directly) it does nothing.
 *
 * The template shows [SUCCESS_KEY] through `fragments/flash :: success`, translated in the reader's language
 * when the page renders.
 */
object Flash {
    /** Flash attribute holding the message key of the success banner. */
    const val SUCCESS_KEY = "successKey"

    /**
     * Flash attribute holding a [SuccessLink]: a link after the success text, such as "Deploy requests" after
     * publishing. Never a path written into the text itself.
     */
    const val SUCCESS_LINK = "successLink"

    /** Flash attribute holding the id of a just deleted user note, for the "Undo" of the user record. */
    const val RESTORE_NOTE_ID = "restoreNoteId"

    /** Shows the success banner with the message [key] on the next page. */
    fun success(key: String) = put(SUCCESS_KEY, key)

    /** [success], then [redirect] unchanged: `return Flash.success(messageKey, redirectUrl)`. */
    fun success(key: String, redirect: String): String {
        success(key)
        return redirect
    }

    /** Adds a link to the success banner of the next page: [path] inside the panel, [textKey] its message key. */
    fun successLink(path: String, textKey: String) = put(SUCCESS_LINK, SuccessLink(path, textKey))

    /** Any other value for the next page; it lives in the session, so it has to be [Serializable]. */
    fun put(name: String, value: Serializable) {
        outputFlashMap()?.put(name, value)
    }

    private fun outputFlashMap(): FlashMap? {
        val attributes = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes ?: return null
        return RequestContextUtils.getOutputFlashMap(attributes.request)
    }
}
