package de.topicelite.admin_panel.services.plane

/** Text für die HTML-Felder von Plane (Beschreibung, Kommentar). */
internal object PlaneHtml {

    fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun escapeWithQuotes(text: String): String = escape(text).replace("\"", "&quot;")
}
