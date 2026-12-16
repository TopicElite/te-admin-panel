package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import java.net.URI

/** Addresses the panel renders as links: only complete http(s) URLs, so no `javascript:` or `data:`. */
object WebUrl {
    private const val MAX_LENGTH = 500
    private val SCHEMES = setOf("http", "https")

    fun problem(url: String): UiMessage? = if (isValid(url)) null else UiMessage("setting.rule.http-url")

    private fun isValid(url: String): Boolean {
        if (url.length > MAX_LENGTH) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme?.lowercase() in SCHEMES && !uri.host.isNullOrBlank() && uri.userInfo == null
    }
}
