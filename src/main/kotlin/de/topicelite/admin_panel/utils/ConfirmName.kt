package de.topicelite.admin_panel.utils

/**
 * Checks the name typed for confirmation against the real one.
 *
 * Why on the server: the lock in the browser (button disabled until the input matches) is only
 * convenience. Calling the route directly (a script, an old bookmark, a form sent twice) bypasses it.
 * Without this check the third stage would be a dummy.
 *
 * Case and surrounding whitespace are ignored, and runs of whitespace inside count as one: none of that
 * is protection, only a hurdle for someone who is right anyway. The inside matters: a first name with a
 * trailing space ("Olaf ") gives "Olaf  Krombacher", but the page shows only ONE space (HTML collapses
 * them), so without normalizing such a character could not be deleted. Browser counterpart:
 * `teNormalizeConfirm` in static/js/te-dialog.js.
 *
 * Same as the check in FiveMCharacterDeleteService, which does this for deleting a character.
 */
object ConfirmName {

    fun matches(typed: String?, expected: String?): Boolean {
        if (expected.isNullOrBlank() || typed == null) return false
        return normalize(typed).equals(normalize(expected), ignoreCase = true)
    }

    private fun normalize(value: String): String = value.trim().replace(WHITESPACE, " ")

    private val WHITESPACE = Regex("\\s+")

    /**
     * The message ends up URL-encoded in a redirect URL and is cut to 400 characters there, so it stays
     * short but still names the expected name, otherwise the user has to guess.
     */
    fun mismatch(expected: String): String =
        "Bestätigungsname stimmt nicht überein (erwartet: \"$expected\")."
}
