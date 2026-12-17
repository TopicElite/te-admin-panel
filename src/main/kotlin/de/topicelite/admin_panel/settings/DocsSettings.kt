package de.topicelite.admin_panel.settings

/**
 * Address of the documentation website (tab "Operations"). The panel shows the user guide itself under `/docs`
 * and links the other two parts of the documentation, Administration and Development, to this website.
 * Public docs: `docs/configuration.md`.
 */
object DocsSettings {
    val WEBSITE_URL = SettingKey(
        key = "docs.website-url",
        type = SettingType.Text,
        default = "https://topicelite.github.io/te-admin-panel/",
        category = SettingCategory.OPERATIONS,
        validate = WebUrl::problem,
    )

    val all: List<SettingKey<*>> = listOf(WEBSITE_URL)
}
