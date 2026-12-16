package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.services.livemap.MapLocations
import java.util.regex.PatternSyntaxException

/**
 * Rules of one community that used to be fixed in the code (tab "Betrieb"). The defaults are neutral:
 * nothing preselected, no slot limit, no named places. Public docs: `docs/configuration.md`.
 *
 * Hausregeln einer Community, die früher fest im Code standen. Standard jeweils neutral.
 */
object HouseRuleSettings {
    private val CATEGORY = SettingCategory.OPERATIONS
    private const val PATTERN_MAX_LENGTH = 200
    private const val GROUP_NAME_MAX_LENGTH = 64
    private val GROUP_NAME = Regex("[A-Za-z0-9_.-]+")

    /** Plates matching this regular expression (whole plate) are preselected to keep when a character is deleted. */
    val KEEP_PLATE_PATTERN = SettingKey(
        key = "characters.delete.keep-plate-pattern",
        type = SettingType.Text,
        default = "",
        category = CATEGORY,
        module = PanelModules.CHARACTERS.key,
        validate = ::plateRule,
    )

    /** Member slots every illegal faction has; 0 = slots are not tracked. */
    val FACTION_BASE_SLOTS = SettingKey(
        key = "factions.base-slots",
        type = SettingType.Number,
        default = 0,
        category = CATEGORY,
        module = PanelModules.FACTIONS.key,
        validate = SettingRules.within(0..1000),
    )

    /** How many extra slots an illegal faction may buy on top. */
    val FACTION_MAX_EXTRA_SLOTS = SettingKey(
        key = "factions.max-extra-slots",
        type = SettingType.Number,
        default = 0,
        category = CATEGORY,
        module = PanelModules.FACTIONS.key,
        validate = SettingRules.within(0..1000),
    )

    /** Faction warns (tab, button, announcement draft). Off hides them; stored warns stay. */
    val FACTION_WARNS = SettingKey(
        key = "factions.warns",
        type = SettingType.Flag,
        default = true,
        category = CATEGORY,
        module = PanelModules.FACTIONS.key,
    )

    /** Faction alliances (tab, dialogs, announcement draft). Off hides them; stored alliances stay. */
    val FACTION_ALLIANCES = SettingKey(
        key = "factions.alliances",
        type = SettingType.Flag,
        default = true,
        category = CATEGORY,
        module = PanelModules.FACTIONS.key,
    )

    /**
     * Test phase and build protection of new factions. Off: a draft becomes active directly, the dates are hidden
     * and the "test phase" announcement draft is gone; stored dates stay.
     */
    val FACTION_TRIAL = SettingKey(
        key = "factions.trial",
        type = SettingType.Flag,
        default = true,
        category = CATEGORY,
        module = PanelModules.FACTIONS.key,
    )

    /** Hour of the day (system time zone) of the daily reminder in tickets that close by themselves. */
    val TICKET_AUTOCLOSE_REMINDER_HOUR = SettingKey(
        key = "tickets.autoclose.reminder-hour",
        type = SettingType.Number,
        default = 19,
        category = CATEGORY,
        module = PanelModules.TICKETS.key,
        validate = SettingRules.within(0..23),
    )

    /** Hours a support rating stays open; the reminders come after a third, two thirds and five sixths. */
    val SUPPORT_RATING_DEADLINE_HOURS = SettingKey(
        key = "support-ratings.deadline-hours",
        type = SettingType.Number,
        default = 72,
        category = CATEGORY,
        module = PanelModules.SUPPORT_RATINGS.key,
        validate = SettingRules.within(6..720),
    )

    /** Minutes after which the team is pinged again while a player still sits in the support waiting room. */
    val VOICE_WAIT_REMINDER_MINUTES = SettingKey(
        key = "voice-support.wait-reminder-minutes",
        type = SettingType.Number,
        default = 5,
        category = CATEGORY,
        module = PanelModules.VOICE_SUPPORT.key,
        validate = SettingRules.within(1..120),
    )

    /** Named places on the live map: `Name|X|Y`, separated by commas. */
    val MAP_LOCATIONS = SettingKey(
        key = "livemap.locations",
        type = SettingType.TextList,
        default = emptyList(),
        category = CATEGORY,
        module = PanelModules.LIVEMAP.key,
        validate = { entries -> if (entries.all { MapLocations.parse(it) != null }) null else UiMessage("setting.rule.map-locations") },
    )

    /**
     * FiveM group (ACE group name) whose members have every IC right in te_staff, also without duty, and may ban and
     * warn from the IC menu. Empty = no such group. Existing installations keep `superadmin` (changeset 231).
     */
    val ALL_RIGHTS_GROUP = SettingKey(
        key = "ic-menu.all-rights-group",
        type = SettingType.Text,
        default = "",
        category = CATEGORY,
        module = PanelModules.IC_MENU.key,
        validate = ::groupNameRule,
    )

    val all: List<SettingKey<*>> = listOf(
        KEEP_PLATE_PATTERN, FACTION_BASE_SLOTS, FACTION_MAX_EXTRA_SLOTS, FACTION_WARNS, FACTION_ALLIANCES, FACTION_TRIAL,
        TICKET_AUTOCLOSE_REMINDER_HOUR, SUPPORT_RATING_DEADLINE_HOURS, VOICE_WAIT_REMINDER_MINUTES, MAP_LOCATIONS,
        ALL_RIGHTS_GROUP,
    )

    private fun groupNameRule(value: String): UiMessage? = when {
        value.length > GROUP_NAME_MAX_LENGTH -> UiMessage("setting.rule.max-length", GROUP_NAME_MAX_LENGTH.toString())
        value.isEmpty() || GROUP_NAME.matches(value) -> null
        else -> UiMessage("setting.rule.item-name")
    }

    private fun plateRule(value: String): UiMessage? {
        if (value.length > PATTERN_MAX_LENGTH) return UiMessage("setting.rule.max-length", PATTERN_MAX_LENGTH.toString())
        if (value.isEmpty()) return null
        return try {
            Regex(value)
            null
        } catch (_: PatternSyntaxException) {
            UiMessage("setting.rule.regex")
        }
    }
}
