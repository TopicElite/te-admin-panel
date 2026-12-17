package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * Notice about new panel versions (tab "Operations"): the panel asks the GitHub releases API of [REPOSITORY]
 * for the latest release, nothing else. Service: `UpdateCheckService`. Public docs: `docs/configuration.md`.
 */
object UpdateCheckSettings {
    private val REPOSITORY_NAME = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})/[A-Za-z0-9._-]{1,100}")

    val ENABLED = SettingKey(
        key = "update-check.enabled",
        type = SettingType.Flag,
        default = true,
        category = SettingCategory.OPERATIONS,
    )
    val REPOSITORY = SettingKey(
        key = "update-check.repository",
        type = SettingType.Text,
        default = "TopicElite/te-admin-panel",
        category = SettingCategory.OPERATIONS,
        validate = { if (REPOSITORY_NAME.matches(it) && ".." !in it) null else UiMessage("setting.rule.repository") },
    )

    val all: List<SettingKey<*>> = listOf(ENABLED, REPOSITORY)
}
