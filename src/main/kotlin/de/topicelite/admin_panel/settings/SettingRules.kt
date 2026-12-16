package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import java.net.URI
import java.nio.file.Path

/** Validation shared by the settings; each rule returns the problem as a message (`setting.rule.*`) or `null`. */
internal object SettingRules {
    private const val MIN_FOLDER_DEPTH = 2
    private val HTTP_SCHEMES = setOf("http", "https")

    fun httpUrl(value: String): UiMessage? {
        val uri = runCatching { URI(value) }.getOrNull()
        val valid = uri != null && uri.scheme?.lowercase() in HTTP_SCHEMES && !uri.host.isNullOrBlank() && uri.userInfo == null
        return if (valid) null else UiMessage("setting.rule.http-url")
    }

    fun within(range: IntRange): (Int) -> UiMessage? =
        { if (it in range) null else UiMessage("setting.rule.within", range.first.toString(), range.last.toString()) }

    fun maxLength(limit: Int): (String) -> UiMessage? = { if (it.length <= limit) null else UiMessage("setting.rule.max-length", limit.toString()) }

    /** Absolute, already normalised, and never a whole drive. */
    fun folder(value: String): UiMessage? {
        val path = runCatching { Path.of(value) }.getOrNull()
        val valid = path != null && path.isAbsolute && path.normalize() == path && path.nameCount >= MIN_FOLDER_DEPTH
        return if (valid) null else UiMessage("setting.rule.folder", MIN_FOLDER_DEPTH.toString())
    }
}
