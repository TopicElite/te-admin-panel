package de.topicelite.admin_panel.scriptmodules.jobs

import de.topicelite.admin_panel.entities.WebUser
import org.springframework.stereotype.Component
import org.springframework.web.context.annotation.RequestScope

/**
 * Data of the job part of the faction page (page slots `faction.tabs` and `faction.tab`, fragments
 * `fivem/job-slots :: faction-tabs` / `faction-content`): tab "Job" with the grades, only with `canViewJobs` and the
 * tables of te_jobs present. Request scope: both slots share one query.
 */
@Component("jobFactionView")
@RequestScope
class JobFactionView(private val jobs: FiveMJobService) {
    private val cache = mutableMapOf<String, View>()

    fun of(job: String, user: WebUser): View = cache.getOrPut(job) {
        val canView = user.permissions.has(JobsModule.VIEW)
        View(
            canViewJobs = canView,
            canManageJobs = user.permissions.has(JobsModule.MANAGE),
            detail = if (canView && runCatching { jobs.tablesPresent() }.getOrNull() == true) runCatching { jobs.getJob(job) }.getOrNull() else null,
        )
    }

    class View(
        val canViewJobs: Boolean,
        val canManageJobs: Boolean,
        val detail: JobDetail?,
    )
}
