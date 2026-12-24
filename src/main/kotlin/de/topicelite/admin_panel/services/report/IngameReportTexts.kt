package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportPlayer
import de.topicelite.admin_panel.entities.IngameReportShot
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure text logic for `/report` (no bean, unit-tested). Texts for the player and the internal thread come
 * in the system language ([BotTexts]): everyone reads the same thread.: validate the topic, defuse free text, build the
 * blocks for the internal thread.
 *
 * ⚠️ The internal thread must **never** contain `<@id>` of a captured player: a mention in a private
 * thread adds the person to it, and they would see everything. So Discord names are plain text, and all
 * free text (topic, FiveM/character names) goes through [defuse].
 */
object IngameReportTexts {
    const val TOPIC_MIN = 5
    const val TOPIC_MAX = 200

    /** Maximum characters per player block (6 blocks + head fit into Discord's 4000). */
    const val PLAYER_BLOCK_MAX = 600

    /** Players per thread message: per block TextDisplay + ActionRow (2 buttons) + separator = 5 components, limit 40. */
    const val PLAYERS_PER_MESSAGE = 6

    /** Time of a report outside Discord, in the system time zone (`SystemTime.format`). */
    const val TIME_PATTERN = "dd.MM.yyyy HH:mm:ss"

    /** Collapses line breaks and repeated spaces, defuses, truncates to [TOPIC_MAX]. */
    fun cleanTopic(raw: String): String =
        defuse(raw.replace(Regex("\\s+"), " ").trim()).take(TOPIC_MAX)

    /** `null` = valid, otherwise the message for the player. */
    fun validateTopic(topic: String, bot: BotTexts): String? = when {
        topic.length < TOPIC_MIN -> bot.get("bot.reports.game.topic-too-short", TOPIC_MIN)
        else -> null
    }

    /**
     * Neutralizes mentions and Markdown links: `@` gets an invisible space (so `<@123>`, `@everyone`,
     * `@here` no longer ping or mention), backticks become apostrophes (otherwise the code block breaks).
     */
    fun defuse(text: String): String = text
        .replace("@", "@​")
        .replace("`", "'")

    fun serverLabel(server: String, bot: BotTexts): String = server.ifBlank { bot.get("bot.reports.server-unknown") }

    fun meters(value: Double): String = "${value.roundToInt()} m"

    fun signedMeters(value: Double): String {
        val r = value.roundToInt()
        return if (r > 0) "+$r m" else if (r < 0) "−${-r} m" else "±0 m"
    }

    fun seatLabel(seat: Int?, bot: BotTexts): String? = when (seat) {
        null -> null
        -1 -> bot.get("bot.reports.seat.driver")
        0 -> bot.get("bot.reports.seat.passenger")
        else -> bot.get("bot.reports.seat.other", (seat + 2).toString())
    }

    /** Character identifier (ESX `char1:abc…`, QBCore `citizenid`) → path to the character page, blank → `null`. */
    fun charPath(identifier: String): String? = CharacterLinks.view(identifier)

    /** Values of the template `REPORT_SNAPSHOT` (head in the internal thread); [reporterLabel] = character (ID) · Discord name (ID). */
    fun headerValues(report: IngameReport, reporterLabel: String, playerCount: Int, bot: BotTexts): Map<String, String> = mapOf(
        "report.id" to report.id.toString(),
        "reporter" to reporterLabel,
        "topic" to report.topic,
        "report.time" to "${DiscordTimestamps.full(report.createdAt)} · ${serverLabel(report.server, bot)}",
        "area" to buildString {
            append(bot.get("bot.reports.area", report.radius.toString(), report.bucket.toString(), playerCount))
            if (report.omittedCount > 0) append(bot.get("bot.reports.area.omitted", report.omittedCount))
        },
        "position" to "x ${report.posX.roundToInt()} · y ${report.posY.roundToInt()} · z ${report.posZ.roundToInt()}",
    )

    /** One player block. [discordLabel] = Discord name from the panel DB (plain text, no mention). */
    fun playerBlock(p: IngameReportPlayer, discordLabel: String?, bot: BotTexts): String {
        val unknown = bot.get("bot.reports.unknown")
        val text = buildString {
            append("**#").append(p.serverId).append(' ').append(p.charName.ifBlank { p.fivemName }).append("**")
            if (p.reporter) append(" · ").append(bot.get("bot.reports.player.reporter"))
            else append(" · ").append(meters(p.distance)).append(" (").append(signedMeters(p.heightDiff)).append(')')
            if (p.onDuty) append(" · ").append(bot.get("bot.reports.player.on-duty"))
            append('\n')
            append("FiveM: ").append(p.fivemName.ifBlank { "–" })
            append(" · Discord: ")
            if (p.discordId != null) append(discordLabel ?: unknown).append(" (`").append(p.discordId).append("`)") else append("–")
            append('\n')
            if (p.job.isNotBlank()) {
                append(bot.get("bot.reports.player.job")).append(' ').append(p.job)
                if (p.jobGrade.isNotBlank()) append(" · ").append(p.jobGrade)
                append('\n')
            }
            append(bot.get("bot.reports.player.condition", p.health.toString(), p.armour.toString()))
            if (p.dead) append(" · ").append(bot.get("bot.reports.player.downed"))
            append('\n')
            val seat = seatLabel(p.vehicleSeat, bot)
            if (seat != null) {
                append(bot.get("bot.reports.player.vehicle")).append(' ').append(p.vehicleModel?.ifBlank { null } ?: unknown)
                p.vehiclePlate?.takeIf { it.isNotBlank() }?.let { append(" · ").append(bot.get("bot.reports.player.plate")).append(" `").append(it.trim()).append('`') }
                append(" · ").append(seat).append('\n')
            }
            append(bot.get("bot.reports.player.weapon")).append(' ').append(p.weapon?.ifBlank { null } ?: bot.get("bot.reports.player.unarmed")).append('\n')
            append(bot.get("bot.reports.player.image")).append(' ').append(shotLabel(p.screenshotStatus, bot))
        }
        return if (text.length <= PLAYER_BLOCK_MAX) text else text.take(PLAYER_BLOCK_MAX - 1) + "…"
    }

    fun shotLabel(status: String, bot: BotTexts): String = when (status) {
        IngameReportShot.OK -> "✅ " + shotStatus(status, bot)
        IngameReportShot.PENDING -> "⏳ " + shotStatus(status, bot)
        IngameReportShot.SKIPPED -> "– " + shotStatus(status, bot)
        else -> "❌ " + shotStatus(status, bot)
    }

    fun shotStatus(status: String, bot: BotTexts): String = when (status) {
        IngameReportShot.PENDING -> bot.get("bot.reports.shot.pending")
        IngameReportShot.OK -> bot.get("bot.reports.shot.ok")
        IngameReportShot.TIMEOUT -> bot.get("bot.reports.shot.timeout")
        IngameReportShot.FAILED -> bot.get("bot.reports.shot.failed")
        IngameReportShot.SKIPPED -> bot.get("bot.reports.shot.skipped")
        IngameReportShot.DELETED -> bot.get("bot.reports.shot.deleted")
        else -> status
    }

    /** File name in the thread: `<serverId>_<name>.jpg`, safe characters only. */
    fun fileName(p: IngameReportPlayer, ext: String): String {
        val name = p.charName.ifBlank { p.fivemName }.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').take(40)
        return "${p.serverId}_${name.ifBlank { "player" }}.$ext"
    }

    /** "Without image: …" line for the last image message, `null` if everyone has one. */
    fun missingLine(players: List<IngameReportPlayer>, bot: BotTexts): String? {
        val missing = players.filter { it.screenshotStatus != IngameReportShot.OK }
        if (missing.isEmpty()) return null
        return bot.get("bot.reports.images.missing", missing.joinToString(", ") {
            "#${it.serverId} ${it.charName.ifBlank { it.fivemName }} (${shotStatus(it.screenshotStatus, bot)})"
        })
    }

    /** In-game text without Discord Markdown. */
    fun plain(text: String): String = text.replace("**", "").replace(Regex("<#\\d+>"), "").trim()

    fun formatMb(bytes: Long): String = String.format(Locale.GERMANY, "%.1f MB", bytes / 1_048_576.0)
}
