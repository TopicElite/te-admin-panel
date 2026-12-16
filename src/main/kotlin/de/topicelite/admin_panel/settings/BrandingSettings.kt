package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * Appearance of the panel (tab "Erscheinungsbild"). Read through `branding/Branding`, which adds the
 * fallbacks. The images are uploaded on the same tab; their settings only hold the name of the stored
 * file (`branding/BrandingImageStore`). Public docs: `docs/configuration.md`.
 */
object BrandingSettings {
    val PANEL_NAME = SettingKey(
        key = "general.panel-name",
        type = SettingType.Text,
        default = "TE Admin Panel",
        category = SettingCategory.APPEARANCE,
        validate = requiredText(60),
    )
    val SHORT_NAME = SettingKey(
        key = "branding.short-name",
        type = SettingType.Text,
        default = "TE",
        category = SettingCategory.APPEARANCE,
        validate = requiredText(12),
    )
    val COMMUNITY_NAME = SettingKey(
        key = "branding.community-name",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.APPEARANCE,
        validate = requiredText(60),
    )
    val LOGIN_TEXT = SettingKey(
        key = "branding.login-text",
        type = SettingType.Text,
        // Unset = the sentence of the login page in the visitor's language (login.subtitle)
        default = null,
        category = SettingCategory.APPEARANCE,
        validate = requiredText(200),
    )
    val ACCENT = SettingKey(
        key = "branding.accent",
        type = SettingType.Color,
        default = HexColor.of("#9fb0c6"),
        category = SettingCategory.APPEARANCE,
        validate = AccentContrast::markerProblem,
    )
    val ACCENT_SOLID = SettingKey(
        key = "branding.accent-solid",
        type = SettingType.Color,
        default = HexColor.of("#566a84"),
        category = SettingCategory.APPEARANCE,
        validate = AccentContrast::solidProblem,
    )
    val IMPRINT_URL = SettingKey(
        key = "branding.imprint-url",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.APPEARANCE,
        validate = WebUrl::problem,
    )
    val PRIVACY_URL = SettingKey(
        key = "branding.privacy-url",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.APPEARANCE,
        validate = WebUrl::problem,
    )

    val FAVICON = storedImage("branding.image.favicon")
    val TOUCH_ICON = storedImage("branding.image.touch-icon")
    val LOGO_DARK = storedImage("branding.image.logo-dark")
    val LOGO_LIGHT = storedImage("branding.image.logo-light")
    val LOGIN_IMAGE = storedImage("branding.image.login")

    val all: List<SettingKey<*>> = listOf(
        PANEL_NAME, SHORT_NAME, COMMUNITY_NAME, LOGIN_TEXT, ACCENT, ACCENT_SOLID, IMPRINT_URL, PRIVACY_URL,
        FAVICON, TOUCH_ICON, LOGO_DARK, LOGO_LIGHT, LOGIN_IMAGE,
    )

    private fun storedImage(key: String) = SettingKey(
        key = key,
        type = SettingType.StoredFile,
        default = null,
        category = SettingCategory.APPEARANCE,
    )

    private fun requiredText(maxLength: Int): (String) -> UiMessage? = {
        when {
            it.isBlank() -> UiMessage("setting.rule.required")
            it.length > maxLength -> UiMessage("setting.rule.max-length", maxLength.toString())
            else -> null
        }
    }
}
