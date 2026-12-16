package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.context.MessageSourceResolvable
import org.springframework.core.io.ClassPathResource
import java.time.LocalDateTime
import java.util.Locale

/**
 * Anleitung zum Herunterladen für KI-Werkzeuge (`/profile/api-tokens/guide.md`). Der Text steht in
 * `templates/profile/api-guide.md`; eingesetzt werden Panel-Name und -Adresse, Nutzer, Zeitpunkt und die Scope-Tabelle
 * aus [ApiTokenScope] — neue Scopes erscheinen so ohne Textänderung. Enthält **nie** einen Token.
 *
 * The guide is documentation for tools, not interface: it is written in one language ([LOCALE], the language of the
 * template), whatever the user's panel language. The scope names, purposes and rights come from the message bundle
 * in that language, so the table always matches the text around it.
 */
object ApiTokenGuide {
    const val FILE_NAME = "panel-api.md"
    private const val TEMPLATE = "templates/profile/api-guide.md"
    /** [render] gets `now` in UTC; the guide shows it in the system time zone. */
    private const val STAMP_PATTERN = "dd.MM.yyyy HH:mm"

    /** Language of [TEMPLATE]; the scope table is rendered in it. */
    val LOCALE: Locale = PanelLanguage.GERMAN.locale

    fun template(): String = ClassPathResource(TEMPLATE).inputStream.use { String(it.readAllBytes(), Charsets.UTF_8) }

    /**
     * [allowed] = Scopes, deren Recht der Nutzer gerade hat (`allowedFor` mit effektiven Rechten).
     * [text] resolves a message in [LOCALE] (`PanelMessages.get(message, ApiTokenGuide.LOCALE)`).
     */
    fun render(
        template: String,
        panelName: String,
        panelUrl: String,
        user: String,
        allowed: Set<ApiTokenScope>,
        now: LocalDateTime,
        text: (MessageSourceResolvable) -> String,
    ): String {
        val base = panelUrl.trimEnd('/')
        return template
            .replace("{{PANEL_NAME}}", panelName)
            .replace("{{PANEL_URL}}", base)
            .replace("{{API_BASE}}", "$base/api/v1")
            .replace("{{USER}}", user.replace("\n", " "))
            .replace("{{GENERATED_AT}}", SystemTime.format(now, STAMP_PATTERN))
            .replace("{{SCOPES}}", scopeTable(allowed, text))
            .replace("{{API_REVISION}}", ApiChanges.REVISION.toString())
    }

    fun scopeTable(allowed: Set<ApiTokenScope>, text: (MessageSourceResolvable) -> String): String = buildString {
        appendLine("| Scope | Bereich | Zweck | Recht im Panel | Für dich wählbar |")
        append("|---|---|---|---|---|")
        ApiTokenScope.entries.forEach { s ->
            appendLine()
            val purpose = text(UiMessage(s.descriptionKey)) + when {
                s.live -> " ⚠️ Wirkt auf dem LIVE-Server."
                s.serverAction -> " ⚡ Führt Befehle auf dem Testserver aus."
                else -> ""
            }
            val group = text(UiMessage(s.group.labelKey))
            val right = text(UiMessage(s.requiredRightKey))
            append("| `${s.key}` | $group | $purpose | $right | ${if (s in allowed) "ja" else "nein"} |")
        }
    }
}
