package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.GameEmployment
import de.topicelite.admin_panel.gameschema.GameEmploymentRepository
import de.topicelite.admin_panel.gameschema.GameFeature
import de.topicelite.admin_panel.gameschema.GameFeatures
import de.topicelite.admin_panel.gameschema.GameJobRepository
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterJobsDto
import de.topicelite.admin_panel.models.fiveMDatabase.MultiJobRow
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Result of a job change.
 *
 * @param viaApi always `true` for a change that reached the game server; kept apart for the callers that only log.
 * @param message message for the page, translated in the controller (`PanelMessages`).
 */
data class JobChangeResult(
    val success: Boolean,
    val viaApi: Boolean,
    val message: UiMessage,
)

/**
 * Job changes on a character — **the** place that keeps the character's job and its employments together.
 *
 * ### The data model
 * The employments (entity `employment` of the schema mapping, kept by a multijob script) are the list of jobs a
 * character holds; the framework's job of the character only marks which of them is **active**. Who writes only the
 * character creates a player with a job he holds no employment for.
 *
 * ### Reading through the mapping, writing through te_bridge
 * Every server maps the table of its multijob script itself; without a mapping the page shows a note
 * ([GameFeature.MULTIJOB]). Changes go to the script through te_bridge (area `multijob`, routes `/v1/multijob/…`):
 * such scripts keep the employments in memory, loaded once at their start and only updated by their own operations.
 * A database write would stay invisible in game until a restart, the player could not even switch to the new job.
 * That is why there is **no database fallback**: without a reachable game server nothing changes and the page says so.
 */
@Service
class CharacterJobService(
    private val employments: GameEmploymentRepository,
    private val characters: GameCharacterRepository,
    private val jobs: GameJobRepository,
    private val gameFeatures: GameFeatures,
    private val fiveMCharacterService: FiveMCharacterService,
    private val fiveMApiService: FiveMApiService,
    private val fiveMMySQLService: FiveMMySQLService,
    private val primaryServer: PrimaryServer,
) {
    private companion object {
        /**
         * The limit is a setting of the script that practically never changes, but [getJobs] runs on every visit of
         * the character page. Without a cache the page would hang at the connect timeout while the game server is
         * down, on every reload.
         */
        const val MAX_JOBS_CACHE_MS = 5 * 60 * 1000L

        val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }

    private class CachedLimit(val value: Int?, val at: Long)

    /** Per server: the game data pages can read from another server than the main server (`PrimaryServer`). */
    private val cachedMaxJobs = ConcurrentHashMap<Long, CachedLimit>()

    /**
     * Limit of the multijob script (te_bridge `getMultijobLimit`) of the server the page works on, cached. A failed
     * call is cached as well (as `null` = no limit known), otherwise every page view runs into the connect timeout again.
     */
    private fun maxJobs(): Int? {
        val server = primaryServer.get()?.id ?: return fiveMApiService.multiJobMaxJobs()
        val now = System.currentTimeMillis()
        cachedMaxJobs[server]?.takeIf { now - it.at < MAX_JOBS_CACHE_MS }?.let { return it.value }
        return fiveMApiService.multiJobMaxJobs().also { cachedMaxJobs[server] = CachedLimit(it, now) }
    }

    /**
     * Jobs of a character for the character page. Without a mapping of the employments the page gets the gap
     * (note with the link to the database page) instead of "database unreachable".
     */
    fun getJobs(id: CharacterId): CharacterJobsDto {
        gameFeatures.gap(GameFeature.MULTIJOB)?.let { return CharacterJobsDto(emptyList(), null, false, problemKey = null, gap = it) }
        val rows = employments.ofCharacter(id)?.let { rowsOf(id, it) }
            ?: return CharacterJobsDto(emptyList(), null, false)
        return CharacterJobsDto(rows = rows, maxJobs = maxJobs(), dbReachable = true)
    }

    /** Active ones first, then by grade (highest first) and name. */
    private fun rowsOf(id: CharacterId, found: List<GameEmployment>): List<MultiJobRow> {
        if (found.isEmpty()) return emptyList()
        val character = characters.find(id)
        val labels = jobs.all().orEmpty().associate { it.name to it.label }
        val gradeLabels = found.map { it.job }.distinct().associateWith { job ->
            jobs.grades(job).orEmpty().filter { it.label.isNotBlank() }.associate { it.grade to it.label }
        }
        return found.map { e ->
            val active = character?.job == e.job
            MultiJobRow(
                identifier = e.characterId,
                jobName = e.job,
                jobLabel = labels[e.job] ?: e.job,
                jobGrade = e.grade,
                gradeLabel = gradeLabels[e.job]?.get(e.grade),
                totalSeconds = e.dutySeconds,
                sessionCount = e.dutyCount,
                createdAt = dateTime(e.hiredAt),
                lastSeen = dateTime(e.lastSeen),
                suspended = e.suspended,
                isActive = active,
                activeGradeMismatch = active && character.jobGrade.let { it != null && it != e.grade },
            )
        }.sortedWith(compareByDescending<MultiJobRow> { it.isActive }.thenByDescending { it.jobGrade }.thenBy { it.jobName })
    }

    /** Text of a point in time of the game database (its wall clock) as UTC; unreadable = `null`. */
    private fun dateTime(text: String?): LocalDateTime? =
        text?.takeIf { it.length >= 19 }
            ?.let { runCatching { LocalDateTime.parse(it.take(19).replace('T', ' '), DATE_TIME) }.getOrNull() }
            ?.let(fiveMMySQLService::utc)

    /** New employment. Refused by the script when its limit is reached or the job is already held. */
    fun addJob(id: CharacterId, jobName: String, grade: Int): JobChangeResult =
        outcome(fiveMApiService.multiJobAdd(id, jobName, grade), UiMessage("fivem.jobs.added", jobName))

    /** Removes an employment. When it was the active job, the multijob script falls back to its default job. */
    fun removeJob(id: CharacterId, jobName: String): JobChangeResult =
        outcome(fiveMApiService.multiJobRemove(id, jobName), UiMessage("fivem.jobs.removed", jobName))

    /** Changes the grade of an employment; the script moves the character's grade along when it is the active job. */
    fun changeGrade(id: CharacterId, jobName: String, grade: Int): JobChangeResult =
        outcome(fiveMApiService.multiJobGrade(id, jobName, grade), UiMessage("fivem.jobs.grade-changed", jobName))

    /**
     * Sets the active job and creates the employment when it is missing.
     *
     * Split on purpose: the **employment** goes through te_bridge (because of the script's cache), the character's
     * job the panel writes **itself** (the framework's table has no cache of the script). When the character is
     * online, `/v1/multijob/active` also sets the runtime job; without it the player would keep the old job until a
     * relog.
     */
    fun setActiveJob(id: CharacterId, jobName: String, grade: Int): JobChangeResult {
        val alreadyEmployed = employments.ofCharacter(id)?.any { it.job == jobName } == true
        val ensure =
            if (alreadyEmployed) fiveMApiService.multiJobGrade(id, jobName, grade)
            else fiveMApiService.multiJobAdd(id, jobName, grade)
        if (ensure !is FiveMCallResult.Ok) return outcome(ensure, UiMessage("fivem.jobs.active-set", jobName))

        val live = fiveMApiService.multiJobSetActive(id, jobName, grade)
        fiveMCharacterService.setCharJob(id, jobName, grade)
        val text = if (live is FiveMCallResult.Ok) UiMessage("fivem.jobs.active-set", jobName)
            else UiMessage("fivem.jobs.active-set.relog", jobName)
        return JobChangeResult(true, true, text)
    }

    private fun outcome(result: FiveMCallResult, success: UiMessage): JobChangeResult = when (result) {
        is FiveMCallResult.Ok -> JobChangeResult(true, true, success)
        is FiveMCallResult.Rejected -> JobChangeResult(false, true, UiMessage("fivem.common.text", result.reason))
        is FiveMCallResult.Unreachable -> JobChangeResult(false, false, UiMessage("fivem.jobs.server-unreachable"))
    }
}
