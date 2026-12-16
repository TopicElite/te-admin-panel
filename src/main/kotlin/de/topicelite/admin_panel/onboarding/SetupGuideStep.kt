package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.ui.Model

/**
 * Where a step stands. Computed from the real settings on every request, never stored. [badge] = `status-badge` variant;
 * the name on screen is the message `guide.state.<name>`.
 */
enum class StepState(val badge: String) : Translatable {
    OPEN("count"),
    DONE("active"),
    SKIPPED("offline"),
    PROBLEM("danger"),
    WAITING("warning"),
    ;

    override val labelKey: String get() = "guide.state." + name.lowercase()

    /** Counts as handled for "x of y" and for the next open step. */
    val settled: Boolean get() = this == DONE || this == SKIPPED
}

/** State of a step with one sentence for the person, e.g. what is missing or what went wrong (template: `@panelMessages.get`). */
data class StepStatus(val state: StepState, val detail: UiMessage? = null) {
    companion object {
        fun done(detail: UiMessage? = null) = StepStatus(StepState.DONE, detail)
        fun open(detail: UiMessage? = null) = StepStatus(StepState.OPEN, detail)
        fun problem(detail: UiMessage) = StepStatus(StepState.PROBLEM, detail)

        /** Several sentences as one message: `guide.join.sentences` (space) or `guide.join.semicolon` ("; "). */
        fun join(parts: List<UiMessage>, separatorKey: String = SENTENCES): UiMessage = parts.reduce { a, b -> UiMessage(separatorKey, a, b) }

        const val SENTENCES = "guide.join.sentences"
        const val SEMICOLON = "guide.join.semicolon"
    }
}

/**
 * One step of the setup guide (`/settings/guide`). Every Spring bean of this type is a step, so a
 * module adds its own by declaring a component; [SetupGuide] sorts them by [order].
 *
 * A step never stores whether it is done: [status] reads the settings it is about. Its texts are messages
 * ([titleKey], [purposeKey], [withoutItKey]; `SetupGuideStepsTest` checks them for the core steps). Its page is the
 * fragment [fragment] in `templates/settings/guide-steps.html` (or a template of the module), filled
 * by [addTo]. Forms post to the existing endpoints with the hidden field `guide` = [key], which sends
 * the person back to this step ([SetupGuideReturn]).
 */
interface SetupGuideStep {
    /** Stable, lower case with dashes; stored in `onboarding.skipped`. Never rename it. */
    val key: String
    val order: Int

    /** Message with the step's name, by default `guide.step.<key>`. */
    val titleKey: String get() = "guide.step.$key"

    /** Message with one or two sentences: what the step is for. */
    val purposeKey: String get() = "$titleKey.purpose"

    /** Message: what does not work without it. */
    val withoutItKey: String get() = "$titleKey.without-it"

    /** Link to the manual section of the step. */
    val docsLink: String

    /** Only owners may change what the step is about; admins see it marked and read-only. */
    val ownerOnly: Boolean get() = false

    /**
     * The first-run setup (`/setup`) may settle this step on its own, e.g. language and time zone. Such a step does
     * not count for [SetupGuide.landingPageAfterLogin]: done by `/setup`, nothing was set up in the guide yet.
     */
    val settledBySetup: Boolean get() = false

    /** Module the step belongs to; the step disappears while the module is off. */
    val module: String? get() = null

    /** Keys of steps that must be done first; until then the step is [StepState.WAITING]. */
    val requires: Set<String> get() = emptySet()

    /** Template fragment that renders the step's form, e.g. `settings/guide-steps :: discordBot`. */
    val fragment: String

    /** `false` hides the step, e.g. when there is nothing to configure. */
    fun applies(): Boolean = true

    fun status(): StepStatus

    /** Adds what [fragment] needs. */
    fun addTo(model: Model) {}
}
