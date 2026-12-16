package de.topicelite.admin_panel.utils

import java.nio.file.Path

/**
 * Builds a path from a name that comes from outside (request, game database) and makes sure it stays
 * inside a base folder: both are normalized, then the result must start with the base. Callers may check
 * the name more strictly before (patterns, allowed characters); this is the check that holds even if such
 * a pattern is ever loosened.
 */
object SafePath {

    class OutsideBaseException(message: String) : IllegalArgumentException(message)

    /**
     * [name] resolved below [base]. Throws [OutsideBaseException] if the result is [base] itself or lies
     * outside it (`..`, absolute paths). Symbolic links are not resolved here; where that matters, check
     * the file with `LinkOption.NOFOLLOW_LINKS`.
     */
    fun resolveInside(base: Path, name: String): Path {
        if (name.isEmpty() || name.indexOf('\u0000') >= 0) throw OutsideBaseException("Ungültiger Dateiname.")
        val root = base.toAbsolutePath().normalize()
        val candidate = root.resolve(name).normalize()
        if (!candidate.startsWith(root) || candidate == root) {
            throw OutsideBaseException("Pfad liegt außerhalb des erlaubten Ordners.")
        }
        return candidate
    }

    /** Like [resolveInside], but `null` instead of an exception. */
    fun resolveInsideOrNull(base: Path, name: String): Path? =
        try { resolveInside(base, name) } catch (_: OutsideBaseException) { null }
}
