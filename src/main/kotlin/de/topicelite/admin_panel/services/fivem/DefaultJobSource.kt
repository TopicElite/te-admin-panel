package de.topicelite.admin_panel.services.fivem

import org.springframework.stereotype.Component

/**
 * The job a character falls back to when a job is taken away ("unemployed"). Core interface: without a job
 * script ([FrameworkDefaultJob]) it is the convention of ESX and QBCore. The script module `jobs` provides the
 * value set in te_jobs as `@Primary` bean. Docs: `docs/modules.md` → "For developers".
 */
interface DefaultJobSource {
    fun defaultJob(): String
}

/** Default without te_jobs: `unemployed`, as ESX and QBCore ship it. */
@Component
class FrameworkDefaultJob : DefaultJobSource {
    override fun defaultJob(): String = FRAMEWORK_DEFAULT_JOB

    companion object {
        const val FRAMEWORK_DEFAULT_JOB = "unemployed"
    }
}
