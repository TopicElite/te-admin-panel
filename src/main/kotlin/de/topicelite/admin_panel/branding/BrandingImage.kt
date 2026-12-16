package de.topicelite.admin_panel.branding

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.SettingKey

private const val KIB = 1024
private const val MIB = 1024 * KIB

/**
 * The images of the appearance tab: limits of an upload and the neutral default in the JAR. The name is the
 * label of its [setting], the hint the message `branding.image.<slug>.hint`.
 */
enum class BrandingImage(
    val slug: String,
    val setting: SettingKey<String>,
    val formats: Set<ImageFormat>,
    val maxBytes: Int,
    val minEdge: Int,
    val square: Boolean,
    val defaultUrl: String,
) {
    FAVICON(
        "favicon", BrandingSettings.FAVICON,
        setOf(ImageFormat.PNG), 256 * KIB, minEdge = 32, square = true, defaultUrl = "/pictures/branding/favicon-32.png",
    ),
    TOUCH_ICON(
        "touch-icon", BrandingSettings.TOUCH_ICON,
        setOf(ImageFormat.PNG), 512 * KIB, minEdge = 120, square = true, defaultUrl = "/pictures/branding/apple-touch-icon.png",
    ),
    LOGO_DARK(
        "logo-dark", BrandingSettings.LOGO_DARK,
        ImageFormat.entries.toSet(), MIB, minEdge = 16, square = false, defaultUrl = "/pictures/branding/logo-dark.svg",
    ),
    LOGO_LIGHT(
        "logo-light", BrandingSettings.LOGO_LIGHT,
        ImageFormat.entries.toSet(), MIB, minEdge = 16, square = false, defaultUrl = "/pictures/branding/logo-light.svg",
    ),
    LOGIN(
        "login", BrandingSettings.LOGIN_IMAGE,
        ImageFormat.entries.toSet(), 5 * MIB, minEdge = 64, square = false, defaultUrl = "/pictures/branding/login.svg",
    );

    val labelKey: String get() = setting.labelKey
    val labelMessage: UiMessage get() = setting.labelMessage
    val hintKey: String get() = "branding.image.$slug.hint"

    /** Upload limits as a message, e.g. "PNG, at most 256 KB, square from 32 × 32". */
    val requirements: UiMessage
        get() {
            val size = if (maxBytes >= MIB) "${maxBytes / MIB} MB" else "${maxBytes / KIB} KB"
            val shape = if (square) "branding.image.requirements.square" else "branding.image.requirements"
            return UiMessage(shape, formats.joinToString(", ") { it.name }, size, minEdge.toString())
        }

    /** Value of the `accept` attribute. */
    val accept: String get() = formats.joinToString(",") { it.mediaType.toString() }

    /** The problem for the user (`branding.image.problem.*`), `null` when [bytes] may be stored. */
    fun problemWith(bytes: ByteArray): UiMessage? {
        if (bytes.size > maxBytes) return UiMessage("branding.image.problem.file-too-large", requirements)
        val info = ImageInspector.inspect(bytes) ?: return UiMessage("branding.image.problem.unsupported", requirements)
        return when {
            info.format !in formats -> UiMessage("branding.image.problem.format", info.format.name, requirements)
            info.width > MAX_EDGE || info.height > MAX_EDGE -> UiMessage("branding.image.problem.too-large", MAX_EDGE.toString())
            info.width < minEdge || info.height < minEdge -> UiMessage("branding.image.problem.too-small", requirements)
            square && info.width != info.height -> UiMessage("branding.image.problem.not-square", requirements)
            else -> null
        }
    }

    companion object {
        private const val MAX_EDGE = 4096

        fun bySlug(slug: String): BrandingImage? = entries.firstOrNull { it.slug == slug }
    }
}
