package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleRegistry

/**
 * Discord bot (tab "Discord"). Token and guild change the connection of the `DiscordGateway`, which
 * rebuilds itself on [SettingChangedEvent]. Role and channel bindings live in their own tables
 * (`discord_role_binding`, `discord_channel_binding`), not here. Public docs: `docs/discord.md`.
 */
object DiscordSettings {
    val BOT_TOKEN = SettingKey(
        key = "discord.bot-token",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.DISCORD,
        secret = true,
        applies = Applies.RECONNECT,
    )
    val GUILD_ID = SettingKey(
        key = "discord.guild-id",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.DISCORD,
        applies = Applies.RECONNECT,
        validate = ::snowflake,
    )
    val SENDS_TO_DISCORD = SettingKey(
        key = "discord.sends-to-discord",
        type = SettingType.Flag,
        default = true,
        category = SettingCategory.DISCORD,
    )
    val WHITELIST_REQUIRED = SettingKey(
        key = "discord.whitelist-required",
        type = SettingType.Flag,
        default = false,
        category = SettingCategory.DISCORD,
    )

    /**
     * Players must be members of the Discord server to join the FiveM server. Off: membership is not checked
     * (and a missing bot no longer locks everyone out); the Discord identifier stays mandatory, because the
     * panel account of a player is their Discord ID.
     */
    val MEMBERSHIP_REQUIRED = SettingKey(
        key = "discord.membership-required",
        type = SettingType.Flag,
        default = true,
        category = SettingCategory.DISCORD,
    )

    /** Keys whose change rebuilds the gateway connection. */
    val CONNECTION_KEYS: Set<String> = setOf(BOT_TOKEN.key, GUILD_ID.key)

    val all: List<SettingKey<*>> = listOf(BOT_TOKEN, GUILD_ID, SENDS_TO_DISCORD, WHITELIST_REQUIRED, MEMBERSHIP_REQUIRED)

    /** Discord IDs: 15–22 digits. Also checks the client ID of the login ([LoginSettings]). */
    internal fun snowflake(value: String): UiMessage? =
        if (value.isEmpty() || value.all(Char::isDigit) && value.length in 15..22) null else UiMessage("setting.rule.snowflake")
}

/**
 * Login providers (tab "Login"). Discord OAuth2 of the panel's own Discord application; without
 * both values the panel starts in setup mode (`docs/owner-and-permissions.md`). Only owners change them.
 */
object LoginSettings {
    val DISCORD_CLIENT_ID = SettingKey(
        key = "login.discord.client-id",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.LOGIN,
        validate = DiscordSettings::snowflake,
    )
    val DISCORD_CLIENT_SECRET = SettingKey(
        key = "login.discord.client-secret",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.LOGIN,
        secret = true,
    )

    val all: List<SettingKey<*>> = listOf(DISCORD_CLIENT_ID, DISCORD_CLIENT_SECRET)
}

/**
 * System language of the panel: for everyone who chose none in the profile and for pages without a
 * signed-in user (tab "Appearance", first step of `/setup`, `i18n/PanelLocaleResolver`, `docs/development.md#texts-and-languages`).
 * The browser's `Accept-Language` does not count.
 */
object LanguageSettings {
    val DEFAULT_LANGUAGE = SettingKey(
        key = "general.language",
        type = SettingType.Choice(PanelLanguage.tags, optionKeyPrefix = "language."),
        default = PanelLanguage.DEFAULT.tag,
        category = SettingCategory.APPEARANCE,
    )

    val all: List<SettingKey<*>> = listOf(DEFAULT_LANGUAGE)
}

/**
 * System time zone: how the panel shows times, reads form input and runs its daily jobs (tab "Appearance",
 * first step of `/setup`, `time/SystemTime`, `docs/development.md#times`). Stored values are UTC, so a change
 * only moves the display and the next run of the jobs.
 */
object TimeZoneSettings {
    val TIME_ZONE = SettingKey(
        key = "general.time-zone",
        type = SettingType.TimeZone,
        default = "UTC",
        category = SettingCategory.APPEARANCE,
        // UTC is only the fallback: the setup guide counts the zone as chosen once stored, a saved "UTC" included
        explicitChoice = true,
    )

    val all: List<SettingKey<*>> = listOf(TIME_ZONE)
}

/**
 * Every setting the panel knows: the core ones plus those of the script modules ([ModuleRegistry.settings]).
 * A key that is not listed here is ignored when read from the DB.
 */
object SettingsRegistry {
    val all: List<SettingKey<*>> = BrandingSettings.all + GameUiSettings.all + LanguageSettings.all + TimeZoneSettings.all + DiscordSettings.all + LoginSettings.all + OperationsSettings.all + HouseRuleSettings.all + UpdateCheckSettings.all + ItemImageSettings.all +
        GrafanaSettings.all + TwitchSettings.all + PlaneSettings.all + CheaterStatsSettings.all + RoadmapSettings.all + DocsSettings.all +
        ModuleRegistry.settings

    private val byKey: Map<String, SettingKey<*>> = all.associateBy { it.key }

    init {
        require(byKey.size == all.size) { "Duplicate setting keys in SettingsRegistry" }
    }

    fun find(key: String): SettingKey<*>? = byKey[key]

    fun inCategory(category: SettingCategory): List<SettingKey<*>> = all.filter { it.category == category }
}
