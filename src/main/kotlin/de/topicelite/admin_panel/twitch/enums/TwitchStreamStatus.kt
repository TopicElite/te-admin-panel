package de.topicelite.admin_panel.twitch.enums

import de.topicelite.admin_panel.i18n.Translatable

/** State of a watched stream; name on screen: `twitch.status.<name>` (`i18n/integrations-pages.properties`). */
enum class TwitchStreamStatus : Translatable {
    /** Stream aus — keine Nachricht, keine Live-Rolle. */
    OFFLINE,

    /** Stream an, Titel passt zur Whitelist — Nachricht existiert, Live-Rolle vergeben. */
    LIVE_POSTED,

    /** Stream an, Titel passt nicht — bewusst keine Nachricht und keine Live-Rolle. */
    LIVE_SUPPRESSED,
    ;

    override val labelKey: String get() = "twitch.status." + name.lowercase().replace('_', '-')
}
