package de.topicelite.admin_panel.branding

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.springframework.stereotype.Service

/** Appearance of the panel for templates (`@branding`) and texts: [BrandingSettings] with their fallbacks. */
@Service("branding")
class Branding(
    private val settings: SettingsService,
    private val images: BrandingImageService,
    private val mainConfig: MainConfig,
) {
    val panelName: String get() = settings.get(BrandingSettings.PANEL_NAME)
    val shortName: String get() = settings.get(BrandingSettings.SHORT_NAME)

    /** For sentences like "Willkommen auf …"; a neutral phrase while no name is set. */
    val communityOrServer: String get() = settings.find(BrandingSettings.COMMUNITY_NAME) ?: "dem Server"

    /** Signature of public posts. */
    val teamSignature: String
        get() = settings.find(BrandingSettings.COMMUNITY_NAME)?.let { "Euer $it-Team" } ?: "Euer Server-Team"

    /** Own text of the login page; `null` = the template shows `login.subtitle` in the visitor's language. */
    val loginText: String? get() = settings.find(BrandingSettings.LOGIN_TEXT)
    val imprintUrl: String? get() = settings.find(BrandingSettings.IMPRINT_URL)
    val privacyUrl: String? get() = settings.find(BrandingSettings.PRIVACY_URL)
    val accent: String get() = settings.get(BrandingSettings.ACCENT).toString()

    val faviconUrl: String get() = images.url(BrandingImage.FAVICON)
    val touchIconUrl: String get() = images.url(BrandingImage.TOUCH_ICON)
    val loginImageUrl: String get() = images.url(BrandingImage.LOGIN)
    val darkLogoUrl: String get() = images.url(BrandingImage.LOGO_DARK)

    /** A panel with one uploaded logo shows it in both themes. */
    val lightLogoUrl: String
        get() = images.uploadedUrl(BrandingImage.LOGO_LIGHT)
            ?: images.uploadedUrl(BrandingImage.LOGO_DARK)
            ?: BrandingImage.LOGO_LIGHT.defaultUrl

    /** Absolute address of the uploaded logo for Discord, which fetches it itself; empty without one. */
    val publicLogoUrl: String
        get() = images.uploadedUrl(BrandingImage.LOGO_DARK)
            ?.takeIf { mainConfig.domain.startsWith("https://") }
            ?.let { mainConfig.domain.trimEnd('/') + it }
            .orEmpty()

    /** Style sheet with the accent colors; its address changes with them, so browsers may cache it. */
    val themeUrl: String
        get() = "${BrandingImageService.PUBLIC_PATH}/theme.css?v=${Integer.toHexString(themeCss().hashCode())}"

    /** Same specificity as `:root` in `te-tokens.css`: a member's own accent (`data-accent`) still wins. */
    fun themeCss(): String =
        ":root { --te-accent-base: $accent; --te-accent-solid: ${settings.get(BrandingSettings.ACCENT_SOLID)}; }\n"

    /** Browser title "<panel name> - <page>". */
    fun pageTitle(page: String?): String = if (page.isNullOrBlank()) panelName else "$panelName - ${page.trim()}"
}
