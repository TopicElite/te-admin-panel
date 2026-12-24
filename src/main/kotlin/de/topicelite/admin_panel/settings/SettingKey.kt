package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage

/**
 * One entry of the settings register: everything the panel needs to store, validate, show and
 * apply a setting. The `/settings` page is built from these entries, so a new setting is one
 * constant in a register object plus its line in [SettingsRegistry.all] plus its texts in the
 * message files: [labelKey] (required) and [helpKey] (optional), see `docs/development.md#texts-and-languages`.
 *
 * [key] is stored in `panel_setting.setting_key` and used for the environment pre-fill
 * `PANEL_SETTING_<KEY>` ([envName]). Never rename a key without a Liquibase data migration.
 */
class SettingKey<T : Any>(
    val key: String,
    val type: SettingType<T>,
    val default: T?,
    val category: SettingCategory,
    /** Module the setting belongs to; `null` = always shown. */
    val module: String? = null,
    /** Encrypted at rest, never sent back to the browser, never logged. */
    val secret: Boolean = false,
    val applies: Applies = Applies.LIVE,
    /** Returns the problem of an invalid value as a message (`setting.rule.*`), `null` when it is fine. */
    val validate: (T) -> UiMessage? = { null },
    /**
     * Page of the documentation website that explains the setting, with an optional anchor (`integrations#grafana`);
     * the settings page links it after the help text in the reader's language. `null` = no link.
     */
    val docs: String? = null,
    /**
     * The default is only a fallback until someone chooses: the settings form shows the field empty (the default as
     * placeholder) while nothing is stored, and saving the default itself stores it, so "chosen" ([SettingsService.isSet])
     * and "left at the default" stay apart. Without it a value equal to the default is not stored.
     */
    val explicitChoice: Boolean = false,
) {
    init {
        require(KEY_PATTERN.matches(key)) { "Invalid setting key '$key'" }
    }

    /** `discord.guild-id` → `PANEL_SETTING_DISCORD_GUILD_ID`. */
    val envName: String get() = "PANEL_SETTING_" + key.uppercase().replace('.', '_').replace('-', '_')

    /** Message key of the field label: `setting.<key>`. */
    val labelKey: String get() = "setting.$key"

    /** Message key of the help text below the field: `setting.<key>.help`; a setting may have none. */
    val helpKey: String get() = "$labelKey.help"

    /** The label as an argument of other messages; falls back to [key] for settings outside the register. */
    val labelMessage: UiMessage get() = UiMessage(labelKey, fallback = key)

    /** Parses and validates a raw string; [Result.failure] is an [InvalidSettingValue] with the message for the user. */
    fun parse(raw: String): Result<T> {
        val value = runCatching { type.parse(raw.trim()) }.getOrElse {
            return Result.failure(InvalidSettingValue(this, type.hint))
        }
        validate(value)?.let { return Result.failure(InvalidSettingValue(this, it)) }
        return Result.success(value)
    }

    override fun toString(): String = "SettingKey($key)"

    companion object {
        private val KEY_PATTERN = Regex("[a-z][a-z0-9]*(?:[.-][a-z0-9]+)*")
    }
}

/** A value a setting does not accept. [userMessage] reads "<label>: <problem>" in the language of the request. */
class InvalidSettingValue(val setting: SettingKey<*>, val problem: UiMessage) :
    IllegalArgumentException("${setting.key}: $problem") {
    val userMessage: UiMessage get() = UiMessage("setting.invalid", setting.labelMessage, problem)
}

/** How a stored string becomes a typed value. [id] picks the input on the settings page, [hint] says what it expects. */
sealed class SettingType<T : Any>(val id: String, val hint: UiMessage) {
    abstract fun parse(raw: String): T
    open fun format(value: T): String = value.toString()

    object Text : SettingType<String>("text", UiMessage("setting.format.text")) {
        override fun parse(raw: String): String = raw
    }

    object Number : SettingType<Int>("number", UiMessage("setting.format.number")) {
        override fun parse(raw: String): Int = raw.toInt()
    }

    object Flag : SettingType<Boolean>("flag", UiMessage("setting.format.flag")) {
        override fun parse(raw: String): Boolean = when (raw.lowercase()) {
            "true", "on", "1", "yes" -> true
            "false", "off", "0", "no", "" -> false
            else -> throw IllegalArgumentException(raw)
        }
    }

    object Color : SettingType<HexColor>("color", UiMessage("setting.format.color")) {
        override fun parse(raw: String): HexColor = HexColor.of(raw)
    }

    /** Name of an uploaded file. Set by its own upload form, never by the settings form. */
    object StoredFile : SettingType<String>("file", UiMessage("setting.format.file")) {
        private val NAME = Regex("[a-z-]+-[0-9a-f]{16}\\.[a-z]{3,4}")

        override fun parse(raw: String): String = raw.also { require(NAME.matches(it)) }
    }

    /** Comma-separated list; blank entries and repetitions are dropped. */
    object TextList : SettingType<List<String>>("text", UiMessage("setting.format.list")) {
        override fun parse(raw: String): List<String> = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        override fun format(value: List<String>): String = value.joinToString(", ")
    }

    /** A time zone ID such as `Europe/Berlin` (`java.time.ZoneId`), shown as a text field with suggestions. */
    object TimeZone : SettingType<String>("time-zone", UiMessage("setting.format.time-zone")) {
        override fun parse(raw: String): String = java.time.ZoneId.of(raw).id.also { require(it in SystemTime.zoneIds) }
    }

    /**
     * One of fixed [options], shown as a select box. The text of an option is the message
     * `<optionKeyPrefix><option>`.
     */
    class Choice(val options: List<String>, val optionKeyPrefix: String) :
        SettingType<String>("choice", UiMessage("setting.format.choice", options.joinToString(", "))) {
        override fun parse(raw: String): String = raw.also { require(it in options) }

        fun optionKey(option: String): String = optionKeyPrefix + option
    }
}

/** When a change takes effect. Listeners of [SettingChangedEvent] decide what RECONNECT means for them. */
enum class Applies { LIVE, RECONNECT }

/**
 * Tabs of the settings page, in this order. A category without settings has no tab. An [integration]
 * has no tab of its own but a page below the tab "Integrations"; its settings belong to one module.
 * The tab's name is the message [labelKey].
 */
enum class SettingCategory(val slug: String, val integration: Boolean = false) : Translatable {
    APPEARANCE("appearance"),
    GAME_UI("game-ui"),
    DISCORD("discord"),
    LOGIN("login"),
    OPERATIONS("operations"),
    ITEM_IMAGES("item-images"),
    GRAFANA("grafana", integration = true),
    TWITCH("twitch", integration = true),
    PLANE("plane", integration = true),
    CHEATERSTATS("cheaterstats", integration = true),
    ROADMAP("roadmap", integration = true),
    ;

    override val labelKey: String get() = "settings.tab.$slug"
}
