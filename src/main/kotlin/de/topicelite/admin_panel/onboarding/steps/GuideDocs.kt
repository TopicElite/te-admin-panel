package de.topicelite.admin_panel.onboarding.steps

/** Sections of the user guide page "Administration" (`docs/handbook/administration.md`) that explain the steps. */
object GuideDocs {
    fun link(step: String): String = "/docs/administration#setup-$step"
}
