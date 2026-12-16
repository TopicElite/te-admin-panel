package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.settings.SettingsService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import de.topicelite.admin_panel.settings.AuditActor

/** A step with its state, as the pages show it. [position] counts from 1. */
data class GuideEntry(val step: SetupGuideStep, val status: StepStatus, val position: Int) {
    val state: StepState get() = status.state
}

/** All steps that apply right now, in order. */
data class GuideProgress(val entries: List<GuideEntry>) {
    val total: Int get() = entries.size
    val done: Int get() = entries.count { it.state == StepState.DONE }
    val skipped: Int get() = entries.count { it.state == StepState.SKIPPED }
    val unsettled: Int get() = entries.count { !it.state.settled }
    val problems: Int get() = entries.count { it.state == StepState.PROBLEM }

    /** First step that is neither done nor skipped; `null` when everything is settled. */
    val next: GuideEntry? get() = entries.firstOrNull { !it.state.settled }

    fun find(key: String): GuideEntry? = entries.firstOrNull { it.step.key == key }

    fun before(key: String): GuideEntry? = entries.indexOfFirst { it.step.key == key }.let { entries.getOrNull(it - 1) }

    fun after(key: String): GuideEntry? = entries.indexOfFirst { it.step.key == key }.takeIf { it >= 0 }?.let { entries.getOrNull(it + 1) }
}

/** What the guide remembers between requests: skipped steps and whether it is hidden. */
interface SetupGuideMemory {
    fun skipped(): Set<String>
    fun setSkipped(keys: Set<String>, actor: String)
    fun hidden(): Boolean
    fun setHidden(hidden: Boolean, actor: String)
}

@Component
class SettingsSetupGuideMemory(private val settings: SettingsService) : SetupGuideMemory {
    override fun skipped(): Set<String> =
        settings.find(SetupGuideSettings.SKIPPED).orEmpty().split(',').filter { it.isNotBlank() }.toSet()

    override fun setSkipped(keys: Set<String>, actor: String) {
        settings.update(SetupGuideSettings.SKIPPED, keys.sorted().joinToString(","), actor)
    }

    override fun hidden(): Boolean = settings.find(SetupGuideSettings.HIDDEN) ?: false

    override fun setHidden(hidden: Boolean, actor: String) {
        settings.update(SetupGuideSettings.HIDDEN, hidden.toString(), actor)
    }
}

/**
 * The setup guide for owners and admins: every [SetupGuideStep] bean, minus those of switched-off
 * modules, with a state computed from the real settings. Remembered are only skipped steps and
 * "hidden" ([SetupGuideMemory]). Docs: `docs/setup-guide.md`.
 */
@Service
class SetupGuide(
    steps: List<SetupGuideStep>,
    private val moduleService: ModuleService,
    private val memory: SetupGuideMemory,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val steps: List<SetupGuideStep> = steps.sortedWith(compareBy<SetupGuideStep>({ it.order }, { it.key }))

    init {
        val keys = this.steps.map { it.key }
        require(keys.size == keys.toSet().size) { "Duplicate setup guide step keys: $keys" }
        this.steps.forEach { step ->
            require(STEP_KEY.matches(step.key)) { "Invalid setup guide step key '${step.key}'" }
            step.requires.forEach { required ->
                val index = keys.indexOf(required)
                require(index in 0 until keys.indexOf(step.key)) { "Step ${step.key} requires ${required}, which is not an earlier step" }
            }
        }
    }

    fun progress(): GuideProgress {
        val skipped = memory.skipped()
        val states = mutableMapOf<String, StepState>()
        val entries = steps.filter(::applies).mapIndexed { index, step ->
            val status = statusOf(step, skipped, states)
            states[step.key] = status.state
            GuideEntry(step, status, index + 1)
        }
        return GuideProgress(entries)
    }

    fun isHidden(): Boolean = memory.hidden()

    /** Marks [key] as skipped. Admins cannot skip what only owners may set up. */
    fun skip(key: String, webUser: WebUser): Boolean {
        val entry = progress().find(key) ?: return false
        if (!mayChange(entry.step, webUser)) return false
        memory.setSkipped(memory.skipped() + key, actor(webUser))
        return true
    }

    fun resume(key: String, webUser: WebUser) {
        val skipped = memory.skipped()
        if (key in skipped) memory.setSkipped(skipped - key, actor(webUser))
    }

    fun setHidden(hidden: Boolean, webUser: WebUser) {
        if (memory.hidden() != hidden) memory.setHidden(hidden, actor(webUser))
    }

    fun mayChange(step: SetupGuideStep, webUser: WebUser): Boolean = webUser.administrator && (!step.ownerOnly || webUser.panelOwner)

    /**
     * Where the owner lands after logging in without a page in mind: the guide while nothing is set up
     * (no step done or skipped; steps that `/setup` settles on its own do not count, [SetupGuideStep.settledBySetup]),
     * else `null` (the dashboard). Admins never land on it.
     */
    fun landingPageAfterLogin(webUser: WebUser): String? {
        if (!webUser.panelOwner || isHidden()) return null
        val progress = progress()
        return if (progress.entries.none { it.state.settled && !it.step.settledBySetup }) PATH else null
    }

    /** The dashboard card "Setup: x of y" for owners and admins, while something is open. */
    fun dashboardCard(webUser: WebUser): GuideProgress? {
        if (!webUser.administrator || isHidden()) return null
        return progress().takeIf { it.unsettled > 0 }
    }

    /** A registered step, whether it applies right now or not. */
    fun knows(key: String): Boolean = registeredKey(key) != null

    /**
     * The key of the registered step named [key], taken from the step itself — never the caller's string,
     * so a value from the request cannot travel on into an address.
     */
    fun registeredKey(key: String): String? = steps.firstOrNull { it.key == key }?.key

    private fun applies(step: SetupGuideStep): Boolean =
        (step.module?.let { moduleService.isEnabled(it) } ?: true) && safely(step, true) { step.applies() }

    private fun statusOf(step: SetupGuideStep, skipped: Set<String>, earlier: Map<String, StepState>): StepStatus {
        val own = safely(step, StepStatus.problem(UiMessage("guide.status.unreadable"))) { step.status() }
        if (own.state == StepState.DONE) return own
        if (step.key in skipped) return StepStatus(StepState.SKIPPED, own.detail)
        val missing = steps.filter { it.key in step.requires && earlier[it.key] != StepState.DONE }
        if (missing.isNotEmpty()) return StepStatus(StepState.WAITING, UiMessage("guide.status.waiting", missing.map { UiMessage(it.titleKey) }))
        return own
    }

    /** A broken step must not take the guide, the dashboard or the login down with it. */
    private fun <T> safely(step: SetupGuideStep, fallback: T, read: () -> T): T = try {
        read()
    } catch (e: Exception) {
        log.warn("Setup guide step {} failed: {}", step.key, e.message)
        fallback
    }

    private fun actor(webUser: WebUser): String = AuditActor.of(webUser)

    companion object {
        const val PATH = "/settings/guide"
        private val STEP_KEY = Regex("[a-z][a-z0-9]*(-[a-z0-9]+)*")
    }
}
