package de.topicelite.admin_panel.utils

import de.topicelite.admin_panel.gameschema.CharacterIdFormat

/**
 * Short, uniform masks for values about players that a text log must not carry in full: character keys, phone
 * numbers, plates. Names are not logged at all. Who changed what stays in the panel's own records (user notes,
 * `panel_audit_log`); the log line only has to be findable next to them.
 *
 * Every mask keeps at most a few characters (`take`/`takeLast` with a small constant), so a log line cannot be
 * used to look a player up.
 */
object LogRedaction {

    /** `char1:3f9a…`, `AB…` for a citizenid, `?(n)` for a key that does not fit [format] ([CharacterIdFormat.masked]). */
    fun characterKey(raw: String?, format: CharacterIdFormat): String = format.masked(raw)

    /** The last four digits (`…1234`); shorter numbers show only their last two, `null`/blank shows `—`. */
    fun phone(number: String?): String {
        val text = number?.trim().orEmpty()
        return when {
            text.isEmpty() -> "—"
            text.length > 6 -> "…" + text.takeLast(4)
            else -> "…" + text.takeLast(2)
        }
    }

    /** The first two characters of the plate (`AB…`); plates of three or fewer show only their length. */
    fun plate(plate: String?): String {
        val text = plate?.trim().orEmpty()
        return when {
            text.isEmpty() -> "—"
            text.length > 3 -> text.take(2) + "…"
            else -> "?(${text.length})"
        }
    }
}
