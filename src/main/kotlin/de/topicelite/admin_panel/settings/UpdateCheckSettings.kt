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

    /**
     * Panel updates through the start script (`deploy/jar/start.sh`, `start.ps1`): off, by the owner's click, or also on
     * their own for PATCH releases in [PANEL_HOUR]. Off by default: with it on, the service may write its own program
     * (the app folder). Without that start script the setting has no effect.
     */
    const val PANEL_OFF = "off"
    const val PANEL_MANUAL = "manual"
    const val PANEL_PATCH = "patch"

    val PANEL_MODE = SettingKey(
        key = "update-panel.mode",
        type = SettingType.Choice(listOf(PANEL_OFF, PANEL_MANUAL, PANEL_PATCH), optionKeyPrefix = "setting.update-panel.mode.option."),
        default = PANEL_OFF,
        category = SettingCategory.OPERATIONS,
    )

    /** Hour in the system time zone; an automatic update waits for it, so the restart lands when few people work. */
    val PANEL_HOUR = SettingKey(
        key = "update-panel.hour",
        type = SettingType.Number,
        default = 4,
        category = SettingCategory.OPERATIONS,
        validate = SettingRules.within(0..23),
    )

    /**
     * Optional token for the attestation lookups of one-click updates (60 an hour per IP without one, shared with the
     * notice). Read access to public repositories is enough; downloads never use it.
     */
    val GITHUB_TOKEN = SettingKey(
        key = "update.github-token",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.OPERATIONS,
        module = "resource-updates",
        secret = true,
    )
    val DOWNLOAD_MAX_MB = SettingKey(
        key = "update.download-max-mb",
        type = SettingType.Number,
        default = 512,
        category = SettingCategory.OPERATIONS,
        module = "resource-updates",
        validate = SettingRules.within(1..4096),
    )

    val all: List<SettingKey<*>> = listOf(ENABLED, REPOSITORY, PANEL_MODE, PANEL_HOUR, GITHUB_TOKEN, DOWNLOAD_MAX_MB)
}
