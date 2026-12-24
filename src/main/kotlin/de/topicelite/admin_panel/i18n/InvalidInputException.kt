package de.topicelite.admin_panel.i18n

/**
 * An input a service refuses. [problem] says why: pages show it in the language of the request ([PanelMessages]), the
 * API in English (`ApiErrors.text`). The exception message only holds the key and is no text for a user.
 */
open class InvalidInputException(val problem: UiMessage) : IllegalArgumentException(problem.toString()) {
    companion object {
        /** The explained problem, or "invalid input" for a plain [IllegalArgumentException] (its message is technical). */
        fun problemOf(e: IllegalArgumentException): UiMessage =
            (e as? InvalidInputException)?.problem ?: UiMessage("common.invalid-input")
    }
}

/** Like `require`, with a problem the reader sees translated. */
inline fun requireInput(condition: Boolean, problem: () -> UiMessage) {
    if (!condition) throw InvalidInputException(problem())
}
