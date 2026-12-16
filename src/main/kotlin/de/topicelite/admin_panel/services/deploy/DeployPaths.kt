package de.topicelite.admin_panel.services.deploy

import de.topicelite.admin_panel.i18n.UiMessage

/** The path list of a deploy request: one path per line, relative to `resources/`. */
object DeployPaths {
    /**
     * Shell characters and wildcards. A deny list instead of an allow list on purpose: FiveM names contain
     * `[]`, spaces, `+` (`adder+hi.ytd`) and `^` (`mp_m_freemode_01^jbib_000_u.ydd`).
     */
    private val FORBIDDEN = setOf('\\', '$', '`', '*', '?')

    fun split(filePaths: String): List<String> = filePaths.split("\n").map { it.trim() }.filter { it.isNotBlank() }

    /** `null` when all paths are acceptable, otherwise the reason for the user. Checked again before every transfer. */
    fun problemMessage(filePaths: String): UiMessage? {
        val paths = split(filePaths)
        if (paths.isEmpty()) return UiMessage("deploy.paths.none")
        for (path in paths) {
            if (path.any { it.isISOControl() || it in FORBIDDEN }) return UiMessage("deploy.paths.forbidden", path)
            val segments = path.trim('/').split('/')
            if (segments.all { it.isBlank() } || segments.any { it == "." || it == ".." }) {
                return UiMessage("deploy.paths.invalid", path)
            }
        }
        return null
    }

    /** [problemMessage] as German text, for the API and the transfer log. */
    fun problem(filePaths: String): String? = problemMessage(filePaths)?.let { m ->
        when (m.key) {
            "deploy.paths.none" -> "Keine Pfade angegeben."
            "deploy.paths.forbidden" -> "Pfad „${m.args[0]}“ enthält unzulässige Zeichen."
            else -> "Pfad „${m.args[0]}“ ist ungültig (Ressourcen-Wurzel, „.“ oder „..“)."
        }
    }
}
