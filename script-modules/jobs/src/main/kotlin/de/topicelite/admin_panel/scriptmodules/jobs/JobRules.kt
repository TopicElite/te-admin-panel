package de.topicelite.admin_panel.scriptmodules.jobs

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.configchannel.ConfigNotifier
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.fivem.DefaultJobSource
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import de.topicelite.admin_panel.services.fivem.FrameworkDefaultJob
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service

/**
 * Game rules of te_jobs that the owner switches in the panel (faction ban on/off, durations, types, default job,
 * size of a new stash).
 * Same keys and checks as `te_jobs/server/rules.lua` (`EDITABLE`).
 *
 * [changedInPanel] = keys with a value from the panel; the others come from `config.lua` of te_jobs.
 * [available] = false: the table `te_jobs_settings` is missing (te_jobs older or not started yet) — then the values
 * are the defaults of te_jobs and nothing can be saved.
 */
data class JobRules(
    val factionBanEnabled: Boolean = true,
    val factionBanTypes: Set<JobType> = setOf(JobType.STATE, JobType.CRIME),
    val maxDays: Int = 365,
    val defaultDays: Int = 5,
    val dismissOnSet: Boolean = false,
    val defaultJob: String = FrameworkDefaultJob.FRAMEWORK_DEFAULT_JOB,
    val stashSlots: Int = DEFAULT_STASH_SLOTS,
    val stashMaxWeight: Int = DEFAULT_STASH_WEIGHT,
    val changedInPanel: Set<String> = emptySet(),
    val available: Boolean = true,
) {
    /** Types with a faction ban in the order of [JobType] (for texts). */
    val factionBanTypeList: List<JobType> get() = JobType.entries.filter { it in factionBanTypes }

    fun changed(key: String): Boolean = key in changedInPanel

    companion object {
        const val ENABLED = "factionBan.enabled"
        const val MAX_DAYS = "factionBan.maxDays"
        const val DEFAULT_DAYS = "factionBan.defaultDays"
        const val DISMISS_ON_SET = "factionBan.dismissOnSet"
        const val TYPES = "factionBanTypes"
        const val DEFAULT_JOB = "defaultJob"
        const val STASH_SLOTS = "stash.slots"
        const val STASH_WEIGHT = "stash.maxWeight"
        val KEYS = listOf(ENABLED, TYPES, MAX_DAYS, DEFAULT_DAYS, DISMISS_ON_SET, DEFAULT_JOB, STASH_SLOTS, STASH_WEIGHT)

        /** Size of a new stash and its bounds, like `TeJobsRules.STASH_SLOTS` / `STASH_WEIGHT`. */
        const val DEFAULT_STASH_SLOTS = 50
        const val DEFAULT_STASH_WEIGHT = 100_000
        val STASH_SLOTS_RANGE = 1..500
        val STASH_WEIGHT_RANGE = 1_000..1_000_000_000

        /** Upper bound of [maxDays], like `TeJobsRules.MAX_BAN_DAYS`. */
        const val MAX_BAN_DAYS = 3650
        private val JOB_NAME = Regex("^[A-Za-z0-9_-]{1,50}$")

        fun validJobName(name: String): Boolean = JOB_NAME.matches(name)

        /**
         * Effective rules from the rows of `te_jobs_settings` (key → panel value ?: file value), made consistent the
         * way `TeJobsRules.apply` does it. Invalid values fall back to the defaults.
         */
        fun of(values: Map<String, JsonNode>, changedInPanel: Set<String>): JobRules {
            val d = JobRules()
            val max = values[MAX_DAYS]?.takeIf { it.canConvertToInt() }?.asInt()?.takeIf { it in 1..MAX_BAN_DAYS } ?: d.maxDays
            val suggested = (values[DEFAULT_DAYS]?.takeIf { it.canConvertToInt() }?.asInt()?.takeIf { it >= 1 } ?: d.defaultDays)
                .coerceAtMost(max)
            // Lua encodes an empty list as `{}` or `[]`, both mean "no type".
            val types = values[TYPES]?.let { node ->
                when {
                    node.isObject && node.size() == 0 -> emptySet<JobType>()
                    !node.isArray -> null
                    else -> node.map { it.asText() }.takeIf { names -> names.all { n -> JobType.entries.any { it.luaValue == n } } }
                        ?.map { JobType.fromLua(it) }?.toSet()
                }
            } ?: d.factionBanTypes
            return JobRules(
                factionBanEnabled = values[ENABLED]?.takeIf { it.isBoolean }?.asBoolean() ?: d.factionBanEnabled,
                factionBanTypes = types,
                maxDays = max,
                defaultDays = suggested,
                dismissOnSet = values[DISMISS_ON_SET]?.takeIf { it.isBoolean }?.asBoolean() ?: d.dismissOnSet,
                defaultJob = values[DEFAULT_JOB]?.takeIf { it.isTextual }?.asText()?.takeIf(::validJobName) ?: d.defaultJob,
                stashSlots = values[STASH_SLOTS]?.takeIf { it.canConvertToInt() }?.asInt()?.takeIf { it in STASH_SLOTS_RANGE } ?: d.stashSlots,
                stashMaxWeight = values[STASH_WEIGHT]?.takeIf { it.canConvertToInt() }?.asInt()?.takeIf { it in STASH_WEIGHT_RANGE } ?: d.stashMaxWeight,
                changedInPanel = changedInPanel,
            )
        }
    }
}

/**
 * Which jobs a faction ban keeps a character out of, as text in the user's language: built from the types
 * (`jobs.faction-ban.hint`), `jobs.faction-ban.hint-none` without types, `jobs.faction-ban.off` when switched off.
 */
fun factionBanHint(rules: JobRules, messages: PanelMessages): String = when {
    !rules.factionBanEnabled -> messages.get("jobs.faction-ban.off")
    rules.factionBanTypes.isEmpty() -> messages.get("jobs.faction-ban.hint-none")
    else -> messages.get("jobs.faction-ban.hint", rules.factionBanTypeList.joinToString(", ") { messages.get(it.labelKey) })
}

/**
 * The faction ban is on for some types, but no job has one of them, so a ban keeps nobody out. Typical right after
 * the start on ESX: every job comes from the framework as legal until someone sets police and the like to state.
 * Without jobs there is nothing to say.
 */
fun factionBanHitsNoJob(rules: JobRules, jobTypes: Collection<JobType>): Boolean =
    rules.factionBanEnabled && rules.factionBanTypes.isNotEmpty() && jobTypes.isNotEmpty() &&
        jobTypes.none { it in rules.factionBanTypes }

/** What the owner sends from the form on `/fivem/jobs`. */
data class JobRulesForm(
    val factionBanEnabled: Boolean,
    val factionBanTypes: Set<JobType>,
    val maxDays: Int,
    val defaultDays: Int,
    val dismissOnSet: Boolean,
    val defaultJob: String,
    val stashSlots: Int,
    val stashMaxWeight: Int,
)

/**
 * Reads and writes `te_jobs_settings` in the game database. The panel writes the column `panel_value` directly and
 * then tells te_bridge ([ConfigNotifier], block `te_jobs/settings`); te_jobs reads the column on that notice, checks
 * it again, keeps the file value for anything it refuses and compares again every few minutes in case a notice got
 * lost. A setting is not held anywhere else in memory.
 * A value equal to the file value is stored as NULL, so a later change in `config.lua` counts again.
 */
@Service
class JobRulesService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val notifier: ConfigNotifier,
) {
    private val mapper = jacksonObjectMapper()

    /** `null` = game database not reachable. */
    fun read(): JobRules? {
        val exists = fiveMMySQLService.onQuery(
            "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'te_jobs_settings'"
        ) { rs -> rs.next() && rs.getInt(1) == 1 } ?: return null
        if (!exists) return JobRules(available = false)
        data class Row(val name: String, val file: JsonNode?, val panel: JsonNode?)
        val rows = fiveMMySQLService.onQuery("SELECT name, file_value, panel_value FROM te_jobs_settings") { rs ->
            buildList<Row> { while (rs.next()) add(Row(rs.getString("name"), parse(rs.getString("file_value")), parse(rs.getString("panel_value")))) }
        } ?: return null
        val values = rows.mapNotNull { r -> (r.panel ?: r.file)?.let { r.name to it } }.toMap()
        return JobRules.of(values, rows.filter { it.panel != null }.map { it.name }.toSet())
    }

    /** Checks the form like te_jobs does. → message key of the first problem, `null` = fine */
    fun check(form: JobRulesForm): String? = when {
        form.maxDays !in 1..JobRules.MAX_BAN_DAYS -> "jobs.rules.error.max-days"
        form.defaultDays !in 1..form.maxDays -> "jobs.rules.error.default-days"
        !JobRules.validJobName(form.defaultJob) -> "jobs.rules.error.default-job"
        form.stashSlots !in JobRules.STASH_SLOTS_RANGE -> "jobs.rules.error.stash-slots"
        form.stashMaxWeight !in JobRules.STASH_WEIGHT_RANGE -> "jobs.rules.error.stash-weight"
        else -> null
    }

    /**
     * Stores the form as panel values (equal to the file value = NULL). → false when the database is not reachable.
     * Call [check] before.
     */
    fun save(form: JobRulesForm, actor: String): Boolean {
        val wanted: Map<String, Any> = mapOf(
            JobRules.ENABLED to form.factionBanEnabled,
            JobRules.TYPES to JobType.entries.filter { it in form.factionBanTypes }.map { it.luaValue },
            JobRules.MAX_DAYS to form.maxDays,
            JobRules.DEFAULT_DAYS to form.defaultDays,
            JobRules.DISMISS_ON_SET to form.dismissOnSet,
            JobRules.DEFAULT_JOB to form.defaultJob,
            JobRules.STASH_SLOTS to form.stashSlots,
            JobRules.STASH_WEIGHT to form.stashMaxWeight,
        )
        val files = fiveMMySQLService.onQuery("SELECT name, file_value FROM te_jobs_settings") { rs ->
            buildMap<String, JsonNode?> { while (rs.next()) put(rs.getString("name"), parse(rs.getString("file_value"))) }
        } ?: return false
        val saved = fiveMMySQLService.inTransaction { conn ->
            wanted.forEach { (key, value) ->
                val node = mapper.valueToTree<JsonNode>(value)
                val panelValue = if (files[key] == node) null else mapper.writeValueAsString(node)
                fiveMMySQLService.updateOn(conn,
                    """INSERT INTO te_jobs_settings (name, panel_value, updated_by) VALUES (?, ?, ?)
                       ON DUPLICATE KEY UPDATE panel_value = VALUES(panel_value), updated_by = VALUES(updated_by)""",
                    key, panelValue, actor.take(100))
            }
            true
        } ?: false
        if (saved) notifier.notifyCurrent(RESOURCE, BLOCK, actor)
        return saved
    }

    /** All panel values back to NULL: the values from `config.lua` count again. */
    fun reset(actor: String): Boolean {
        val done = fiveMMySQLService.onUpdatePreparedCount(
            "UPDATE te_jobs_settings SET panel_value = NULL, updated_by = ? WHERE panel_value IS NOT NULL", actor.take(100)
        ) >= 0
        if (done) notifier.notifyCurrent(RESOURCE, BLOCK, actor)
        return done
    }

    private fun parse(json: String?): JsonNode? =
        json?.let { runCatching { mapper.readTree(it) }.getOrNull() }?.takeUnless { it.isNull || it.isMissingNode }

    private companion object {
        const val RESOURCE = "te_jobs"
        const val BLOCK = "settings"
    }
}

/**
 * Default job for the core ([DefaultJobSource]): `defaultJob` of te_jobs as stored in `te_jobs_settings`, without
 * the table (or database) the convention `unemployed`.
 */
@Component
@Primary
class TeJobsDefaultJob(private val rules: JobRulesService) : DefaultJobSource {
    override fun defaultJob(): String = rules.read()?.defaultJob ?: FrameworkDefaultJob.FRAMEWORK_DEFAULT_JOB
}
