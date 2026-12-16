package de.topicelite.admin_panel.utils

import java.net.URI
import java.net.URISyntaxException

/**
 * Redirect targets that stay inside the panel. A remembered address (Spring's saved request after the
 * login) is absolute and built from the `Host` header of the original request; only its path and query
 * are kept, so the browser stays on the host it is already on, whatever that header said.
 */
object LocalRedirect {

    /**
     * Path and query of [url] (`/a/b?c=d`), or `null` if [url] has none that is safe to redirect to:
     * not starting with a single `/`, protocol-relative (`//host`), backslashes (browsers read `/\host` as
     * `//host`) or control characters.
     */
    fun pathOf(url: String?): String? {
        if (url.isNullOrBlank() || url.any { it.isISOControl() } || url.contains('\\')) return null
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return null
        }
        val path = uri.rawPath?.takeIf { it.isNotEmpty() } ?: return null
        if (!path.startsWith("/") || path.startsWith("//")) return null
        val local = StringBuilder(path.length + 1).append('/').append(path, 1, path.length)
        uri.rawQuery?.let { local.append('?').append(it) }
        return local.toString()
    }
}
