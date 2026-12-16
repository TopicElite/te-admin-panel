package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import kotlin.math.pow

/** sRGB color `#rrggbb` with the contrast ratio of WCAG 2.x. */
@JvmInline
value class HexColor private constructor(private val hex: String) {

    fun contrastTo(other: HexColor): Double {
        val lighter = maxOf(luminance(), other.luminance())
        val darker = minOf(luminance(), other.luminance())
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(): Double =
        0.2126 * linear(hex.substring(1, 3)) + 0.7152 * linear(hex.substring(3, 5)) + 0.0722 * linear(hex.substring(5, 7))

    private fun linear(channel: String): Double {
        val value = channel.toInt(16) / 255.0
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    override fun toString(): String = hex

    companion object {
        private val PATTERN = Regex("#[0-9a-fA-F]{6}")

        fun of(text: String): HexColor {
            require(PATTERN.matches(text)) { "Not a color: $text" }
            return HexColor(text.lowercase())
        }
    }
}

/**
 * Contrast rules of the two accent tones (`static/css/te-tokens.css`, section 4): the marker sits on
 * the dark surfaces, the solid tone carries white text and is the marker of the light theme.
 */
object AccentContrast {
    private const val MARKER_MINIMUM = 3.0
    private const val TEXT_MINIMUM = 4.5
    private val WHITE = HexColor.of("#ffffff")

    /** `--te-hi` of the theme "dark", the brightest surface a marker sits on: what passes here passes on all others. */
    private val BRIGHTEST_DARK_SURFACE = HexColor.of("#252a33")

    fun markerProblem(color: HexColor): UiMessage? =
        problem(color.contrastTo(BRIGHTEST_DARK_SURFACE), MARKER_MINIMUM, "setting.rule.contrast-marker")

    fun solidProblem(color: HexColor): UiMessage? =
        problem(color.contrastTo(WHITE), TEXT_MINIMUM, "setting.rule.contrast-solid")

    /** Ratios as numbers: the message formats them in the language of the request (`{0,number,0.0}`). */
    private fun problem(ratio: Double, minimum: Double, key: String): UiMessage? =
        if (ratio >= minimum) null else UiMessage(key, ratio, minimum)
}
