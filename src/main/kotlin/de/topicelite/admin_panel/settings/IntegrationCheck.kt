package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.ui.Model
import java.io.Serializable

/**
 * Outcome of one step of "Verbindung testen". [label] and [message] are messages for the page
 * (`settings/integration.html` renders them with `@panelMessages`); a check's own texts are `integration.check.*`.
 * A flash attribute, so [Serializable].
 */
data class CheckResult(val label: UiMessage, val success: Boolean, val message: UiMessage) : Serializable {
    /** Same shape as a server check (`GameServerController.CheckResult`), which the guide renders with the same row. */
    val skipped: Boolean get() = false
}

/** A check that failed for a reason the check itself names; [problem] is shown on the page. */
class CheckFailure(val problem: UiMessage) : RuntimeException(problem.key)

/** Adds what an integration shows besides its settings (e.g. mapping tables) to its page. */
interface IntegrationPanel {
    val category: SettingCategory

    fun addTo(model: Model)
}

/** Tries the connections of one integration. Reads only, changes nothing. */
interface IntegrationCheck {
    val category: SettingCategory

    fun run(): List<CheckResult>

    /**
     * Runs [attempt] and turns its message, or its exception, into a result for the page: a [CheckFailure]
     * keeps its message, any other exception shows its own (technical, untranslated) text.
     */
    fun check(label: UiMessage, attempt: () -> UiMessage): CheckResult = try {
        CheckResult(label, true, attempt())
    } catch (e: CheckFailure) {
        CheckResult(label, false, e.problem)
    } catch (e: Exception) {
        CheckResult(label, false, UiMessage(TECHNICAL_ERROR, e.message ?: e.javaClass.simpleName))
    }

    companion object {
        /** `{0}` only: the text of an exception from a client library, shown as it came. */
        const val TECHNICAL_ERROR = "integration.check.error"
    }
}
