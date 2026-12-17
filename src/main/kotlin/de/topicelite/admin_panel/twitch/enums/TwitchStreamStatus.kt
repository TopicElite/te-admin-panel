package de.topicelite.admin_panel.twitch.enums

import de.topicelite.admin_panel.i18n.Translatable

/** State of a watched stream; name on screen: `twitch.status.<name>` (`i18n/integrations-pages.properties`). */
enum class TwitchStreamStatus : Translatable {
    /** Offline: no message, no live role. */
    OFFLINE,

    /** Live with a whitelisted title: message posted, live role granted. */
    LIVE_POSTED,

    /** Live with a non-matching title: deliberately no message and no live role. */
    LIVE_SUPPRESSED,
    ;

    override val labelKey: String get() = "twitch.status." + name.lowercase().replace('_', '-')
}
