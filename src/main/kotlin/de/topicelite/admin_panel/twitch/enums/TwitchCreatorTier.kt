package de.topicelite.admin_panel.twitch.enums

/**
 * Creator-Stufe eines Streamers — eine reine **Einstufung durchs Team**, kein berechneter Wert.
 * Die Wochen-Kennzahlen auf der Detailseite sind Entscheidungsgrundlage dafür, hebt oder senkt
 * die Stufe aber nie von selbst.
 *
 * Am Streamer ist das Feld **nullable**: „keine Stufe" ist der Normalzustand, solange niemand
 * eingestuft hat. Ein Default wie `CREATOR` würde behaupten, jemand hätte entschieden.
 *
 * [level] ist zugleich die Stufe des Creator Codes in `te_creatorcode` (1–3): Die Code-Stufe folgt
 * immer der Creator-Stufe (`docs/integrations.md`).
 */
enum class TwitchCreatorTier(val displayName: String, val color: String, val level: Int) {
    CREATOR("Creator", "#94a3b8", 1),
    CREATOR_PLUS("Creator Plus", "#3b82f6", 2),
    CREATOR_ULTRA("Creator Ultra", "#a855f7", 3),
    ;

    companion object {
        /** Stufe des Creator Codes (`te_creatorcode_codes.tier` in `te_creatorcode`) → Creator-Stufe. */
        fun ofLevel(level: Int): TwitchCreatorTier? = entries.firstOrNull { it.level == level }
    }
}
