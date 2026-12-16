package de.topicelite.admin_panel.scriptmodules.jobs

import de.topicelite.admin_panel.i18n.Translatable
import java.util.Locale

/**
 * Jobs aus `te_jobs` (Resource im Panel-Repo, `te_jobs/`). Siehe `docs/jobs-world.md`.
 *
 * Ein Job besteht aus drei Tabellen der Game-DB, alle von `te_jobs`:
 * - `te_jobs` — Name, Label, Whitelist, `managed`, Einstellungen als JSON (`data`) → [JobSettings]
 * - `te_jobs_grades` — Ränge → [JobGrade]
 * - `te_jobs_points` — Standorte → [JobPoint]
 * Jobs, die nur das Framework kennt, spiegelt `te_jobs` beim Start hinein (`managed = 0`).
 */

/** Zeile der Übersicht `/fivem/jobs`. */
data class JobListItem(
    val name: String,
    val label: String,
    val whitelisted: Boolean,
    val grades: Int,
    val points: Int,
    /** `te_jobs` ist Quelle (einmal über te_jobs gespeichert); sonst Spiegel des Frameworks. */
    val managed: Boolean,
    val type: JobType,
    val members: Int,
    /** `false` = server not reachable: [members] only from the database, online players may be missing. */
    val membersLive: Boolean = true,
) {
    /** `false` = Name aus dem Framework mit Großbuchstaben o. Ä.: `te_jobs` speichert ihn nicht. */
    val validName: Boolean get() = JOB_NAME_PATTERN.matches(name)
}

/** Wie `NAME_PATTERN` in `te_jobs/server/jobs/grades.lua`. Lua vergleicht Jobnamen mit Groß/klein. */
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
 * Einstellungen eines Jobs — Abbild von `te_jobs.data` (`{ type, bossGrades }`), geprüft von `SaveJobSettings`
 * in `te_jobs/server/jobs/exports.lua`. Which types count as faction (faction ban) is a game rule of te_jobs ([JobRules]).
 */
data class JobSettings(
    val type: JobType = JobType.LEGAL,
    /** Rang-**Namen** (nicht Nummern) mit Boss-Recht; QBCore/Qbox bekommen daraus `isboss`. */
    val bossGrades: List<String> = emptyList(),
)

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
    // Lager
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
    /** `te_jobs` ist Quelle; `false` = Spiegel, beim ersten Speichern übernommen. */
    val managed: Boolean,
    val grades: List<JobGrade>,
    val settings: JobSettings,
    val points: List<JobPoint>,
    /** Belegung je Rang (aktiver Job der Charaktere, über die Schema-Zuordnung). */
    val membersByGrade: Map<Int, Int>,
    /** `false` = server not reachable: [membersByGrade] only from the database, online players may be missing. */
    val membersLive: Boolean = true,
) {
    val validName: Boolean get() = JOB_NAME_PATTERN.matches(name)
}
