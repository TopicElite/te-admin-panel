package de.topicelite.admin_panel.scriptmodules.jobs

import de.topicelite.admin_panel.i18n.Translatable
import java.util.Locale

/**
 * Jobs of `te_jobs` (resource `te_jobs/` in this repository). See `docs/jobs-world.md`.
 *
 * A job consists of three tables of the game DB, all owned by `te_jobs`:
 * - `te_jobs`: name, label, whitelist, `managed`, settings as JSON (`data`) → [JobSettings]
 * - `te_jobs_grades`: grades → [JobGrade]
 * - `te_jobs_points`: locations → [JobPoint]
 * Jobs known only to the framework are mirrored by `te_jobs` at start (`managed = 0`).
 */

/** Row of the overview `/fivem/jobs`. */
data class JobListItem(
    val name: String,
    val label: String,
    val whitelisted: Boolean,
    val grades: Int,
    val points: Int,
    /** `te_jobs` is the source (saved once through te_jobs); otherwise a mirror of the framework. */
    val managed: Boolean,
    val type: JobType,
    val members: Int,
    /** `false` = server not reachable: [members] only from the database, online players may be missing. */
    val membersLive: Boolean = true,
) {
    /** `false` = name from the framework with capitals or the like: `te_jobs` does not save it. */
    val validName: Boolean get() = JOB_NAME_PATTERN.matches(name)
}

/** Like `NAME_PATTERN` in `te_jobs/server/jobs/grades.lua`. Lua compares job names case-sensitively. */
val JOB_NAME_PATTERN = Regex("^[a-z0-9_]+$")

enum class JobType(val luaValue: String, val color: String) : Translatable {
    LEGAL("legal", "var(--accent-blue)"),
    STATE("state", "var(--accent-green)"),
    CRIME("crime", "var(--danger)");

    override val labelKey: String get() = "jobs.type.$luaValue"

    companion object {
        fun fromLua(v: String?): JobType = entries.firstOrNull { it.luaValue == v } ?: LEGAL
    }
}

data class JobGrade(
    val grade: Int,
    val name: String,
    val label: String,
    val salary: Int,
)

/**
 * Settings of a job, mirror of `te_jobs.data` (`{ type, bossGrades, services }`), checked by `SaveJobSettings`
 * in `te_jobs/server/jobs/exports.lua`. Which types count as faction (faction ban) is a game rule of te_jobs ([JobRules]).
 */
data class JobSettings(
    val type: JobType = JobType.LEGAL,
    /** Grade **names** (not numbers) with boss rights; QBCore/Qbox derive `isboss` from them. */
    val bossGrades: List<String> = emptyList(),
    /** Own entry of the services app (`services`); `null` = te_jobs uses `services.directory` of its config. */
    val services: JobServices? = null,
)

/**
 * What a job shows in the services app of te_apps (`te_jobs.data.services`). Checked again by `TeJobsDirectory.clean`
 * in `te_jobs/server/directory.lua`. show, call, message, place and blips replace the config entry; label, logo, top,
 * shop, menu and autoDuty only when set (empty text or `null` = the value from `services.directory` of the config).
 */
data class JobServices(
    val show: Boolean = true,
    val call: Boolean = true,
    val message: Boolean = true,
    /** Text under the name, empty = te_apps uses the title of the first blip. */
    val place: String = "",
    val blips: List<JobServiceBlip> = emptyList(),
    /** Name in the app, empty = config value (else the label of the job). */
    val label: String = "",
    /** Picture link (https only, see [isLogoLink]) until a boss sets one in the app, empty = config value. */
    val logo: String = "",
    /** Listed first. `null` = config value. */
    val top: Boolean? = null,
    /** Opened and closed by hand instead of "open while somebody is on duty". `null` = config value. */
    val shop: Boolean? = null,
    /** Menu card in the boss menu. `null` = config value. */
    val menu: Boolean? = null,
    /** Always on duty in this job. `null` = config value. */
    val autoDuty: Boolean? = null,
) {
    /** The blips as the text area shows them: one per line, `x, y, title`. */
    val blipsText: String get() = blips.joinToString("\n") { it.line }

    /** Selected option of the three-way selects of the card ("default" / "yes" / "no"), by field name. */
    val flags: Map<String, String>
        get() = mapOf("top" to flagValue(top), "shop" to flagValue(shop), "menu" to flagValue(menu), "autoDuty" to flagValue(autoDuty))

    companion object {
        const val MAX_PLACE = 60
        const val MAX_TITLE = 60
        const val MAX_BLIPS = 10
        const val MAX_LABEL = 50
        const val MAX_LOGO = 500
        /** Like `MAX_COORD` in `te_jobs/server/directory.lua`. */
        const val MAX_COORD = 10000.0

        /** Same pattern as `TeJobsDirectory.isLink` in te_jobs: https, a host name, a path without spaces. */
        private val LOGO = Regex("""^https://[A-Za-z0-9.\-]+/\S*$""")

        fun isLogoLink(value: String): Boolean = value.length <= MAX_LOGO && LOGO.matches(value)

        /** Value of a three-way select: "yes" / "no", anything else (also "default") = `null` (config value). */
        fun parseFlag(value: String?): Boolean? = when (value) {
            "yes" -> true
            "no" -> false
            else -> null
        }

        /** Selected option of a three-way select for [flag]. */
        fun flagValue(flag: Boolean?): String = when (flag) {
            true -> "yes"
            false -> "no"
            null -> "default"
        }

        private val LINE = Regex("""^\s*(-?\d+(?:[.,]\d+)?)\s*[,;\s]\s*(-?\d+(?:[.,]\d+)?)\s*(?:[,;]\s*(.*))?$""")

        /**
         * Reads the text area of the card: one blip per line, `x, y, title` (title optional, decimal point or
         * comma with a space as separator). Empty lines are skipped. → blips, or the number (from 1) of the first bad line.
         */
        fun parseBlips(text: String?): Pair<List<JobServiceBlip>, Int?> {
            val out = mutableListOf<JobServiceBlip>()
            text.orEmpty().lines().forEachIndexed { i, raw ->
                if (raw.isBlank()) return@forEachIndexed
                val m = LINE.matchEntire(raw) ?: return out to i + 1
                val x = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                val y = m.groupValues[2].replace(',', '.').toDoubleOrNull()
                if (x == null || y == null || kotlin.math.abs(x) > MAX_COORD || kotlin.math.abs(y) > MAX_COORD) return out to i + 1
                if (out.size >= MAX_BLIPS) return out to i + 1
                out.add(JobServiceBlip(x, y, m.groupValues[3].trim().take(MAX_TITLE)))
            }
            return out to null
        }
    }
}

data class JobServiceBlip(val x: Double, val y: Double, val title: String = "") {
    val line: String get() = String.format(Locale.ROOT, "%.2f, %.2f", x, y) + if (title.isEmpty()) "" else ", $title"
}

enum class JobPointKind(val luaValue: String) : Translatable {
    STASH("stash"),
    CLOAKROOM("cloakroom");

    override val labelKey: String get() = "jobs.point-kind.$luaValue"

    companion object {
        fun fromLua(v: String?): JobPointKind? = entries.firstOrNull { it.luaValue == v }
    }
}

data class JobPoint(
    val id: Long,
    val job: String,
    val kind: JobPointKind,
    val label: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val heading: Double,
    val radius: Double,
    val minGrade: Int,
    // Stash
    val slots: Int?,
    val maxWeight: Int?,
    val shared: Boolean,
    val global: Boolean,
    val cooled: Boolean,
    val stashName: String?,
    val updatedBy: String?,
) {
    val coordsText: String get() = String.format(Locale.ROOT, "%.2f, %.2f, %.2f, %.1f", x, y, z, heading)
}

data class JobDetail(
    val name: String,
    val label: String,
    val whitelisted: Boolean,
    /** `te_jobs` is the source; `false` = mirror, taken over on the first save. */
    val managed: Boolean,
    val grades: List<JobGrade>,
    val settings: JobSettings,
    val points: List<JobPoint>,
    /** Occupancy per grade (active job of the characters, through the schema mapping). */
    val membersByGrade: Map<Int, Int>,
    /** `false` = server not reachable: [membersByGrade] only from the database, online players may be missing. */
    val membersLive: Boolean = true,
) {
    val validName: Boolean get() = JOB_NAME_PATTERN.matches(name)
}
