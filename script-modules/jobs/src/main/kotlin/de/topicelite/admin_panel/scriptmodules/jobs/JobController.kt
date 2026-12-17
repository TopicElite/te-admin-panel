package de.topicelite.admin_panel.scriptmodules.jobs

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.DetectedIntegrations
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.modules.ResourceState
import de.topicelite.admin_panel.modules.ScriptResources
import de.topicelite.admin_panel.services.fivem.FiveMCallResult
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.faction.FactionService
import de.topicelite.admin_panel.services.fivem.FiveMStashService
import de.topicelite.admin_panel.utils.ConfirmName
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.util.UriUtils
import java.nio.charset.StandardCharsets

/**
 * Jobs aus `te_jobs` (`/fivem/jobs`) — siehe `docs/jobs-world.md`.
 *
 * `canViewJobs` liest, `canManageJobs` schreibt. **Jede Schreibaktion wirkt sofort** auf dem
 * verbundenen FiveM-Server: kein Entwurf, kein Deploy. Ist der Server nicht erreichbar, wird nichts
 * geschrieben (kein DB-Fallback, Begründung in [FiveMJobService]). Läuft `te_jobs` auf dem Hauptserver nicht
 * ([ScriptResources]), zeigen die Seiten eine Hinweis-Karte statt Daten und schreiben nichts.
 *
 * The game rules of te_jobs (card on `/fivem/jobs`, [JobRulesService]) are changed by owners and admins only.
 */
@Controller
class JobController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val jobService: FiveMJobService,
    private val factionService: FactionService,
    private val stashService: FiveMStashService,
    private val events: org.springframework.context.ApplicationEventPublisher,
    private val scriptResources: ScriptResources,
    private val rules: JobRulesService,
    private val messages: PanelMessages,
    private val servers: GameServerService,
) {
    /** `te_jobs` läuft auf dem Hauptserver (laut letzter Meldung von te_bridge). */
    private fun running() = scriptResources.state(JobsModule.KEY) == ResourceState.RUNNING

    private fun notRunning(ra: RedirectAttributes): String {
        ra.addFlashAttribute("error", messages.get("jobs.error.not-running"))
        return "redirect:/fivem/jobs"
    }


    private fun actor(webUser: WebUser) =
        FiveMJobService.Actor("Panel: ${webUser.user.username}", "discord:${webUser.user.discordIdLong}")

    private fun jobUrl(name: String, tab: String? = null): String {
        val base = "/fivem/jobs/" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8)
        return if (tab != null) "redirect:$base?tab=$tab" else "redirect:$base"
    }

    /** Ergebnis eines Schreibaufrufs als Flash-Meldung; [okKey] mit [okArgs] ist die Erfolgsmeldung. */
    private fun flash(ra: RedirectAttributes, result: FiveMCallResult, okKey: String, vararg okArgs: Any?) {
        when (result) {
            FiveMCallResult.Ok -> ra.addFlashAttribute("success", messages.get(okKey, *okArgs))
            is FiveMCallResult.Rejected -> ra.addFlashAttribute("error", messages.get("jobs.error.rejected", rejectText(result.reason)))
            FiveMCallResult.Unreachable -> ra.addFlashAttribute("error", messages.get("jobs.error.unreachable"))
        }
    }

    /** Die Gründe kommen als Schlüssel aus `te_jobs`/`te_bridge` — hier lesbar machen; Unbekanntes bleibt wörtlich. */
    private fun rejectText(reason: String): String {
        val arg = reason.substringAfter(':')
        return when {
            reason == "grade_in_use" -> messages.get("jobs.reject.grade-in-use")
            reason == "no_grades" -> messages.get("jobs.reject.no-grades")
            reason == "bad_name" -> messages.get("jobs.reject.bad-name")
            reason == "name_exists_ci" -> messages.get("jobs.reject.name-exists-ci")
            reason == "bad_label" -> messages.get("jobs.reject.bad-label")
            reason == "bad_type" -> messages.get("jobs.reject.bad-type")
            reason == "unknown_job" -> messages.get("jobs.reject.unknown-job")
            reason == "job_in_use" -> messages.get("jobs.reject.job-in-use")
            reason == "protected_job" -> messages.get("jobs.reject.protected-job")
            reason == "members_unknown" -> messages.get("jobs.reject.members-unknown")
            reason == "no_framework" -> messages.get("jobs.reject.no-framework")
            reason == "no_inventory" -> messages.get("jobs.reject.no-inventory")
            reason == "not_found" -> messages.get("jobs.reject.not-found")
            reason == "faction_ban_off" -> messages.get("jobs.faction-ban.off")
            reason.startsWith("bad_grade:") -> messages.get("jobs.reject.bad-grade", arg)
            reason.startsWith("grade_in_use:") -> messages.get("jobs.reject.grade-in-use-nr", arg)
            reason.startsWith("bad_from:") || reason.startsWith("duplicate_from:") -> messages.get("jobs.reject.stale-grades")
            reason.startsWith("duplicate_grade:") -> messages.get("jobs.reject.duplicate-grade", arg)
            else -> reason
        }
    }

    /** Hint below the type of a job: which types count as faction (game rules of te_jobs). */
    private fun factionTypesText(r: JobRules): String = when {
        !r.factionBanEnabled -> messages.get("jobs.settings.type.faction-ban-off")
        r.factionBanTypes.isEmpty() -> messages.get("jobs.settings.type.faction-ban-none")
        else -> messages.get("jobs.settings.type.faction-ban", r.factionBanTypeList.joinToString(", ") { messages.get(it.labelKey) })
    }

    // ══════════════ Lesen ══════════════

    @GetMapping("/fivem/jobs")
    fun list(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewJobs")) return "redirect:/dashboard?NoPermission"

        val resource = scriptResources.state(JobsModule.KEY)
        val tables = if (resource == ResourceState.RUNNING) jobService.tablesPresent() else null
        val jobs = if (tables == true) jobService.listJobs() else null
        model.addAttribute("webUser", webUser)
        model.addAttribute("resourceState", resource.name)
        model.addAttribute("dbReachable", resource != ResourceState.RUNNING || (tables != null && (tables == false || jobs != null)))
        model.addAttribute("installed", resource == ResourceState.RUNNING && tables == true)
        model.addAttribute("jobs", jobs ?: emptyList<Any>())
        model.addAttribute("canManage", webUser.permissions.has("canManageJobs"))
        // Game rules of te_jobs: everybody with canViewJobs reads them, only owners/admins change them.
        val jobRules = if (tables == true) rules.read() else null
        model.addAttribute("rules", jobRules)
        model.addAttribute("factionBanHitsNoJob",
            jobRules != null && jobs != null && factionBanHitsNoJob(jobRules, jobs.map { it.type }))
        model.addAttribute("factionBanTypesText",
            jobRules?.factionBanTypeList?.joinToString(", ") { messages.get(it.labelKey) } ?: "")
        model.addAttribute("canEditRules", webUser.administrator && jobRules?.available == true)
        model.addAttribute("jobTypes", JobType.entries)
        return "fivem/jobs"
    }

    @GetMapping("/fivem/jobs/{name}")
    fun detail(
        @PathVariable name: String,
        @RequestParam(required = false) tab: String?,
        model: Model, authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewJobs")) return "redirect:/dashboard?NoPermission"

        if (!running() || jobService.tablesPresent() != true) return "redirect:/fivem/jobs"
        val job = jobService.getJob(name) ?: run {
            ra.addFlashAttribute("error", messages.get("jobs.error.not-found", name))
            return "redirect:/fivem/jobs"
        }

        model.addAttribute("webUser", webUser)
        model.addAttribute("job", job)
        model.addAttribute("settings", job.settings)
        // Card "services app": own entry or the defaults of an empty one (te_jobs then uses its config).
        model.addAttribute("servicesOwn", job.settings.services != null)
        model.addAttribute("services", job.settings.services ?: JobServices())
        model.addAttribute("tab", tab ?: "grades")
        model.addAttribute("canManage", webUser.permissions.has("canManageJobs"))
        model.addAttribute("pointKinds", JobPointKind.entries)
        model.addAttribute("jobTypes", JobType.entries)
        val jobRules = rules.read() ?: JobRules()
        model.addAttribute("factionBanHint", factionTypesText(jobRules))
        // Size a new stash starts with (te_jobs setting stash.slots / stash.maxWeight).
        model.addAttribute("stashDefaults", jobRules)
        // false = the inventory on the main server has no stashes (te_bridge): stash points are not available.
        model.addAttribute("stashesAvailable", DetectedIntegrations.stashSupport(DetectedIntegrations.read(servers.primary()?.integrations)))
        model.addAttribute("factions", factionService.findByJobName(name))
        // Lager-Standorte → Lager-Ansicht (/fivem/stash). Nur mit dem Lager-Recht, und nur im Reiter
        // Standorte: eine Abfrage auf ox_inventory für alle Lagernamen des Jobs.
        val canStashes = webUser.permissions.canViewFiveMStashes
        model.addAttribute("canStashes", canStashes)
        if (canStashes && tab == "points") {
            val presence = stashService.presenceByNames(job.points.mapNotNull { it.stashName })
            model.addAttribute("stashDbReachable", presence != null)
            model.addAttribute("stashPresence", presence ?: emptyMap<String, Any>())
        }

        model.addAttribute("memberTotal", job.membersByGrade.values.sum())
        // Flotte, Fraktionsgaragen, Handy-Firma: Seiten-Stellen der Skript-Module (job.tabs, job.tab, job.stats, job.points …).
        return "fivem/job-detail"
    }

    // ══════════════ Schreiben ══════════════

    /**
     * Game rules of te_jobs (faction ban on/off, types, durations, dismiss on set, default job). Writes
     * `te_jobs_settings.panel_value` straight into the game database; te_jobs reads it within 10 seconds.
     */
    @PostMapping("/fivem/jobs/rules")
    fun saveRules(
        @RequestParam(defaultValue = "false") factionBanEnabled: Boolean,
        @RequestParam(required = false) factionBanTypes: List<JobType>?,
        @RequestParam maxDays: Int,
        @RequestParam defaultDays: Int,
        @RequestParam(defaultValue = "false") dismissOnSet: Boolean,
        @RequestParam defaultJob: String,
        @RequestParam(defaultValue = "50") stashSlots: Int,
        @RequestParam(defaultValue = "100000") stashMaxWeight: Int,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        if (rules.read()?.available != true) {
            ra.addFlashAttribute("error", messages.get("jobs.rules.error.unavailable"))
            return "redirect:/fivem/jobs"
        }
        val form = JobRulesForm(factionBanEnabled, factionBanTypes.orEmpty().toSet(), maxDays, defaultDays, dismissOnSet, defaultJob.trim(),
            stashSlots, stashMaxWeight)
        rules.check(form)?.let { key ->
            ra.addFlashAttribute("error", messages.get(key, JobRules.MAX_BAN_DAYS))
            return "redirect:/fivem/jobs#rules"
        }
        if (rules.save(form, actor(webUser).id)) ra.addFlashAttribute("success", messages.get("jobs.rules.saved"))
        else ra.addFlashAttribute("error", messages.get("jobs.rules.error.db"))
        return "redirect:/fivem/jobs#rules"
    }

    /** Drops every value set in the panel: the `config.lua` of te_jobs counts again. */
    @PostMapping("/fivem/jobs/rules/reset")
    fun resetRules(authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        if (rules.reset(actor(webUser).id)) ra.addFlashAttribute("success", messages.get("jobs.rules.reset-done"))
        else ra.addFlashAttribute("error", messages.get("jobs.rules.error.db"))
        return "redirect:/fivem/jobs#rules"
    }

    /** Neuer Job: ein einziger Startrang, den Rest pflegt man danach im Reiter „Ränge". */
    @PostMapping("/fivem/jobs")
    fun create(
        @RequestParam name: String,
        @RequestParam label: String,
        @RequestParam(defaultValue = "false") whitelisted: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageJobs")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)

        // Nicht still umwandeln: das Formular schreibt beim Tippen klein, und wer die Route direkt
        // aufruft, bekommt eine Ablehnung statt eines Namens, den er so nicht wollte.
        val jobName = name.trim()
        if (!NAME.matches(jobName)) {
            ra.addFlashAttribute("error", messages.get("jobs.error.bad-name", jobName))
            return "redirect:/fivem/jobs"
        }
        jobService.getJob(jobName)?.let { existing ->
            ra.addFlashAttribute("error", messages.get("jobs.error.exists", jobName))
            return jobUrl(existing.name)
        }
        val result = jobService.saveJob(
            jobName, label.trim(), whitelisted,
            listOf(FiveMJobService.GradeForm("employees", messages.get("jobs.create.first-grade"), 0, null)), actor(webUser),
        )
        flash(ra, result, "jobs.success.created", jobName)
        return if (result == FiveMCallResult.Ok) jobUrl(jobName) else "redirect:/fivem/jobs"
    }

    @PostMapping("/fivem/jobs/{name}/grades")
    fun saveGrades(
        @PathVariable name: String,
        @RequestParam label: String,
        @RequestParam(defaultValue = "false") whitelisted: Boolean,
        @RequestParam(required = false) gradesText: String?,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageJobs")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        if (jobService.getJob(name) == null) {
            ra.addFlashAttribute("error", messages.get("jobs.error.not-found", name))
            return "redirect:/fivem/jobs"
        }

        // Zeilen aus jobs.js: name|label|gehalt|boss|from. Zeilenposition = neue Rangnummer,
        // from = bisherige (leer = neuer Rang). Umnummerieren der Spieler macht te_jobs (SaveJob).
        val rows = (gradesText ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }.map { it.split('|') }
        val grades = rows.map { p ->
            FiveMJobService.GradeForm(
                name = p.getOrElse(0) { "" }.trim(),
                label = p.getOrElse(1) { "" }.trim(),
                salary = p.getOrElse(2) { "" }.trim().toIntOrNull() ?: -1,
                from = p.getOrElse(4) { "" }.trim().toIntOrNull(),
            )
        }
        val bossGrades = rows.filter { it.getOrElse(3) { "0" }.trim() == "1" }.map { it[0].trim() }

        flash(ra, jobService.saveJob(name, label.trim(), whitelisted, grades, actor(webUser), bossGrades),
            "jobs.success.grades-saved")
        return jobUrl(name, "grades")
    }

    @PostMapping("/fivem/jobs/{name}/settings")
    fun saveSettings(
        @PathVariable name: String,
        @RequestParam(defaultValue = "LEGAL") type: JobType,
        @RequestParam(required = false) servicesMode: String?,
        @RequestParam(defaultValue = "false") servicesShow: Boolean,
        @RequestParam(defaultValue = "false") servicesCall: Boolean,
        @RequestParam(defaultValue = "false") servicesMessage: Boolean,
        @RequestParam(defaultValue = "") servicesPlace: String,
        @RequestParam(defaultValue = "") servicesBlips: String,
        @RequestParam(defaultValue = "") servicesLabel: String,
        @RequestParam(defaultValue = "") servicesLogo: String,
        @RequestParam(required = false) servicesTop: String?,
        @RequestParam(required = false) servicesShop: String?,
        @RequestParam(required = false) servicesMenu: String?,
        @RequestParam(required = false) servicesAutoDuty: String?,
        request: HttpServletRequest,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageJobs")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        val job = jobService.getJob(name) ?: run {
            ra.addFlashAttribute("error", messages.get("jobs.error.not-found", name))
            return "redirect:/fivem/jobs"
        }
        // Card "services app": own entry in the job data, or none (te_jobs uses services.directory of its config).
        // Without the field (another form) the entry stays as it is.
        val services = if (servicesMode == null) job.settings.services else if (servicesMode != "own") null else {
            val (blips, badLine) = JobServices.parseBlips(servicesBlips)
            if (badLine != null) {
                ra.addFlashAttribute("error", messages.get("jobs.services.error.blip-line", badLine, JobServices.MAX_BLIPS))
                return jobUrl(name, "settings")
            }
            val logo = servicesLogo.trim()
            if (logo.isNotEmpty() && !JobServices.isLogoLink(logo)) {
                ra.addFlashAttribute("error", messages.get("jobs.services.error.logo", JobServices.MAX_LOGO))
                return jobUrl(name, "settings")
            }
            JobServices(
                show = servicesShow, call = servicesCall, message = servicesMessage,
                place = servicesPlace.trim().take(JobServices.MAX_PLACE), blips = blips,
                label = servicesLabel.trim().take(JobServices.MAX_LABEL), logo = logo,
                top = JobServices.parseFlag(servicesTop), shop = JobServices.parseFlag(servicesShop),
                menu = JobServices.parseFlag(servicesMenu), autoDuty = JobServices.parseFlag(servicesAutoDuty),
            )
        }
        // Boss-Rechte pflegt der Reiter Ränge; hier bleiben sie, wie sie sind.
        val settings = JobSettings(type = type, bossGrades = job.settings.bossGrades, services = services)
        flash(ra, jobService.saveSettings(name, settings, actor(webUser)), "jobs.success.settings-saved")
        // Felder der Skript-Module (Seiten-Stelle „job.settings“) speichern die Module selbst.
        val params = request.parameterMap.mapValues { it.value.firstOrNull().orEmpty() }
        val saved = de.topicelite.admin_panel.modules.SlotFormSavedEvent("job.settings", name, params, webUser, job.label)
        events.publishEvent(saved)
        if (saved.errors.isNotEmpty()) ra.addFlashAttribute("error", saved.errors.joinToString(" "))
        return jobUrl(name, "settings")
    }

    /**
     * Job löschen — Stufe 3: der getippte Job-Name wird HIER geprüft, nicht nur im Browser (`docs/architecture.md#conventions`).
     * Belegung prüft te_jobs (`job_in_use`), die Fraktions-Verknüpfung das Panel.
     */
    @PostMapping("/fivem/jobs/{name}/delete")
    fun delete(
        @PathVariable name: String,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageJobs")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)

        if (!ConfirmName.matches(confirmName, name)) {
            ra.addFlashAttribute("error", messages.get("jobs.error.confirm-name", name))
            return jobUrl(name)
        }
        val factions = factionService.findByJobName(name)
        if (factions.isNotEmpty()) {
            ra.addFlashAttribute("error", messages.get("jobs.error.faction-uses-job", factions.joinToString(", ") { it.name }))
            return jobUrl(name)
        }

        val deleted = try {
            jobService.deleteJob(name, actor(webUser))
        } catch (e: java.io.IOException) {
            ra.addFlashAttribute("error", messages.get("jobs.error.backup-failed", e.message.orEmpty()))
            return jobUrl(name)
        }
        flash(ra, deleted.result, "jobs.success.deleted", name, deleted.backupFile.orEmpty())
        return if (deleted.result == FiveMCallResult.Ok) "redirect:/fivem/jobs" else jobUrl(name)
    }

    @PostMapping("/fivem/jobs/{name}/points")
    fun savePoint(
        @PathVariable name: String,
        @RequestParam(required = false) id: Long?,
        @RequestParam kind: JobPointKind,
        @RequestParam(required = false) label: String?,
        @RequestParam coords: String,
        @RequestParam(defaultValue = "1.5") radius: Double,
        @RequestParam(defaultValue = "0") minGrade: Int,
        @RequestParam(required = false) slots: Int?,
        @RequestParam(required = false) maxWeight: Int?,
        @RequestParam(defaultValue = "false") privateStash: Boolean,
        @RequestParam(defaultValue = "false") global: Boolean,
        @RequestParam(defaultValue = "false") cooled: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageJobs")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)

        val c = FiveMJobService.parseCoords(coords)
        if (c.size < 3) {
            ra.addFlashAttribute("error", messages.get("jobs.error.coords"))
            return jobUrl(name, "points")
        }
        val result = jobService.savePoint(
            FiveMJobService.PointForm(
                id = id, job = name, kind = kind, label = label?.trim().orEmpty(), coords = c,
                radius = radius, minGrade = minGrade, slots = slots, maxWeight = maxWeight,
                shared = !privateStash, global = global, cooled = cooled,
            ),
            actor(webUser),
        )
        val kindName = messages.get(kind.labelKey)
        if (id == null) flash(ra, result, "jobs.success.point-created", kindName) else flash(ra, result, "jobs.success.point-saved", kindName)
        return jobUrl(name, "points")
    }

    @PostMapping("/fivem/jobs/{name}/points/{id}/delete")
    fun deletePoint(
        @PathVariable name: String, @PathVariable id: Long,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageJobs")) return "redirect:/dashboard?NoPermission"
        if (!running()) return notRunning(ra)
        flash(ra, jobService.deletePoint(id, actor(webUser)), "jobs.success.point-deleted")
        return jobUrl(name, "points")
    }

    companion object {
        private val NAME = Regex("^[a-z0-9_]{2,50}$")
    }
}
