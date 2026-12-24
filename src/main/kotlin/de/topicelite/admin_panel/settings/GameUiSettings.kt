package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import java.net.URI

/**
 * Look of the in-game screens of te_bridge and the resources built on it (tab "Game UI", right after
 * "Appearance"). Every setting is optional: unset means te_bridge keeps its own value (its config,
 * else its default). te_bridge fetches the set ones from `GET /api/fivem/server/ui-theme` ([GameUiTheme.toJson]);
 * a change is pushed to it at once (`services/fivem/UiThemePush`). Public docs: `docs/configuration.md`.
 *
 * Choices have no default, so the settings page offers an empty "not set" option for them. The accent is a text
 * field, not a color picker: a color input always carries a value and could not stay unset.
 */
object GameUiSettings {
    private val CATEGORY = SettingCategory.GAME_UI

    /** Every key of the tab starts with this; the push listens for it. */
    const val PREFIX = "game-ui."

    val ACCENT = text("accent", GameUiTheme::accentProblem)
    val FONT = choice("font", GameUiTheme.FONTS)
    val CORNERS = choice("corners", GameUiTheme.CORNERS)
    val MOTION = choice("motion", GameUiTheme.MOTIONS)
    val GLOW = choice("glow", GameUiTheme.GLOWS)
    val SURFACE = choice("surface", GameUiTheme.SURFACES)
    val LOGO = text("logo", GameUiTheme::logoProblem)
    val SCALE = text("scale", GameUiTheme::scaleProblem)
    val CURRENCY = text("currency", GameUiTheme::currencyProblem)
    val NUMBER_LOCALE = text("number-locale", GameUiTheme::numberLocaleProblem)

    /** Not part of the look: how players use interaction points (te_bridge area `target`), sent along in the same JSON. */
    val INTERACTION = choice("interaction", GameUiTheme.INTERACTIONS)

    val all: List<SettingKey<*>> = listOf(ACCENT, FONT, CORNERS, MOTION, GLOW, SURFACE, LOGO, SCALE, CURRENCY, NUMBER_LOCALE, INTERACTION)

    private fun text(name: String, rule: (String) -> UiMessage?) = SettingKey(
        key = PREFIX + name,
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        validate = rule,
    )

    private fun choice(name: String, options: List<String>) = SettingKey(
        key = PREFIX + name,
        type = SettingType.Choice(options, optionKeyPrefix = "setting.$PREFIX$name.option."),
        default = null,
        category = CATEGORY,
    )
}

/**
 * Rules of the game UI fields and the JSON te_bridge gets. Field names and values are shared with te_bridge's
 * Lua and the in-game scripts, so they stay as they are: `accent`, `font`, `corners`, `motion`, `glow`, `surface`,
 * `logo`, `scale`, `currency`, `numberLocale`, and `interaction` (read by te_bridge's target area, not by the NUI).
 */
object GameUiTheme {
    val FONTS = listOf("fira", "dm-sans")
    val CORNERS = listOf("sharp", "rounded")
    val MOTIONS = listOf("normal", "reduced", "off")
    val GLOWS = listOf("off", "on")
    val SURFACES = listOf("opaque", "translucent")
    val INTERACTIONS = listOf("auto", "target", "prompt")

    const val MIN_SCALE = 0.75
    const val MAX_SCALE = 1.5

    private val ACCENT = Regex("#[0-9a-fA-F]{6}")
    private val LOGO_FILE = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}\\.(png|jpg|jpeg|webp|svg)")
    private val SCALE = Regex("[0-9](\\.[0-9]{1,3})?")
    private val CURRENCY = Regex("[A-Z]{3}")
    private val NUMBER_LOCALE = Regex("[a-z]{2,3}(-[A-Z]{2})?")
    private const val MAX_LOGO_URL = 500

    /** Characters that would break out of a CSS `url("…")` or an HTML attribute in the game. */
    private val UNSAFE_IN_URL = setOf('"', '\'', '(', ')', '\\', '<', '>', '`')

    fun accentProblem(value: String): UiMessage? = if (ACCENT.matches(value)) null else UiMessage("setting.rule.hex-color")

    /** A complete https address, or the plain name of a file in te_bridge's logo folder (no folders, no `..`). */
    fun logoProblem(value: String): UiMessage? =
        if (LOGO_FILE.matches(value) || isHttpsUrl(value)) null else UiMessage("setting.rule.game-logo")

    fun scaleProblem(value: String): UiMessage? {
        val scale = value.takeIf { SCALE.matches(it) }?.toDouble()
        return if (scale != null && scale in MIN_SCALE..MAX_SCALE) null else UiMessage("setting.rule.game-scale", MIN_SCALE, MAX_SCALE)
    }

    fun currencyProblem(value: String): UiMessage? = if (CURRENCY.matches(value)) null else UiMessage("setting.rule.currency")

    fun numberLocaleProblem(value: String): UiMessage? =
        if (NUMBER_LOCALE.matches(value)) null else UiMessage("setting.rule.number-locale")

    private fun isHttpsUrl(value: String): Boolean {
        if (value.length > MAX_LOGO_URL || value.any { it in UNSAFE_IN_URL || it.isWhitespace() }) return false
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
    }

    /**
     * The fields set in the panel, nothing else: an unset (or no longer valid) setting is left out, so te_bridge
     * keeps its own value for it. [value] reads a setting, `null` = not set ([SettingsService.find]).
     */
    fun toJson(value: (SettingKey<String>) -> String?): Map<String, Any> = buildMap {
        value(GameUiSettings.ACCENT)?.let { put("accent", it.lowercase()) }
        value(GameUiSettings.FONT)?.let { put("font", it) }
        value(GameUiSettings.CORNERS)?.let { put("corners", it) }
        value(GameUiSettings.MOTION)?.let { put("motion", it) }
        value(GameUiSettings.GLOW)?.let { put("glow", it) }
        value(GameUiSettings.SURFACE)?.let { put("surface", it) }
        value(GameUiSettings.LOGO)?.let { put("logo", it) }
        value(GameUiSettings.SCALE)?.let { put("scale", it.toDouble()) }
        value(GameUiSettings.CURRENCY)?.let { put("currency", it) }
        value(GameUiSettings.NUMBER_LOCALE)?.let { put("numberLocale", it) }
        value(GameUiSettings.INTERACTION)?.let { put("interaction", it) }
    }

    /** [toJson] from the stored settings. */
    fun toJson(settings: SettingsService): Map<String, Any> = toJson { settings.find(it) }
}
