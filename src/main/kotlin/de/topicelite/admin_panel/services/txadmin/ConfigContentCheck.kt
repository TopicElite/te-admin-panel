package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.MAX_BYTES
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.SERVER_CFG
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService.ConfigException

/**
 * Prüft den Inhalt einer `.cfg` vor dem Schreiben: Fehler werfen [ConfigException] (nichts wird
 * geschrieben), Warnungen kommen zurück. Nachgebaut nach txAdmins eigenem Editor
 * (`validateModifyServerConfig`, 8.1.1): ohne Endpunkt startet der Server nicht. Dazu: ein `exec` auf
 * eine Panel-Config, die es nicht gibt, ließe z. B. `sv_licenseKey` stumm weg.
 */
internal object ConfigContentCheck {
    private const val FIRST_PRINTABLE = 0x20
    private const val DELETE_CHAR = '\u007f'
    private val REQUIRED_ENDPOINTS = listOf("endpoint_add_tcp", "endpoint_add_udp")

    /** [existingPaths] liest die Dateien des Servers, nur wenn ein `exec` auf eine Panel-Config zeigt. */
    fun check(serverName: String, path: String, text: String, existingPaths: () -> Set<String>): List<UiMessage> {
        requireSize(text)
        requireNoControlChars(text)
        val lines = commandLines(text)
        if (path == SERVER_CFG) requireEndpoints(lines)
        val warnings = execWarnings(serverName, lines, existingPaths).toMutableList()
        if (lines.any { it.startsWith("+set") }) warnings += UiMessage("txadmin.config.plus-set")
        return warnings
    }

    private fun requireSize(text: String) {
        if (text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) throw ConfigException(UiMessage("txadmin.config.too-large", MAX_BYTES / 1024))
    }

    private fun requireNoControlChars(text: String) {
        text.forEachIndexed { i, c ->
            if (c.code < FIRST_PRINTABLE && c != '\n' && c != '\t' || c == DELETE_CHAR) {
                throw ConfigException(UiMessage("txadmin.config.control-char", (text.substring(0, i).count { it == '\n' } + 1).toString()))
            }
        }
    }

    /** Zeilen ohne Leerzeilen und Kommentare. */
    private fun commandLines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }

    private fun requireEndpoints(lines: List<String>) {
        REQUIRED_ENDPOINTS.forEach { endpoint ->
            if (lines.none { it.startsWith("$endpoint ") }) throw ConfigException(UiMessage("txadmin.config.endpoint-missing", endpoint))
        }
    }

    private fun execWarnings(serverName: String, lines: List<String>, existingPaths: () -> Set<String>): List<UiMessage> {
        val existing by lazy(existingPaths)
        return lines.filter { it.startsWith("exec ") }.mapNotNull { line ->
            val target = line.removePrefix("exec ").trim().substringBefore(" #").trim().trim('"')
            when {
                target.startsWith("@") -> null
                !TxAdminConfigFileStore.isAllowedPath(target) -> UiMessage("txadmin.config.exec-outside", target)
                target !in existing -> throw ConfigException(UiMessage("txadmin.config.exec-missing", target, serverName))
                else -> null
            }
        }
    }
}
