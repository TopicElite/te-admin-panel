package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.MAX_BYTES
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigFileStore.Companion.SERVER_CFG
import de.topicelite.admin_panel.services.txadmin.TxAdminConfigService.ConfigException

/**
 * Checks the content of a `.cfg` before writing: errors throw [ConfigException] (nothing is written),
 * warnings are returned. Modelled on txAdmin's own editor (`validateModifyServerConfig`, 8.1.1): without an
 * endpoint the server does not start. Also: an `exec` of a panel config that does not exist would silently
 * drop e.g. `sv_licenseKey`.
 */
internal object ConfigContentCheck {
    private const val FIRST_PRINTABLE = 0x20
    private const val DELETE_CHAR = '\u007f'
    private val REQUIRED_ENDPOINTS = listOf("endpoint_add_tcp", "endpoint_add_udp")

    /** [existingPaths] reads the server's files, only when an `exec` points to a panel config. */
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

    /** Lines without blank lines and comments. */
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
