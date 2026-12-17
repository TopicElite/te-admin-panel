package de.topicelite.admin_panel.services.plane

/** Text for Plane's HTML fields (description, comment). */
internal object PlaneHtml {

    fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun escapeWithQuotes(text: String): String = escape(text).replace("\"", "&quot;")
}
