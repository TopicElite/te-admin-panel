package de.topicelite.admin_panel.gameserver.files

/** A path that would leave its root, lexically or through a symlink. */
class UnsafePathException(message: String) : SecurityException(message)

/**
 * A path below the root of a [FileAccess], always with `/` and free of anything that could leave the
 * root lexically. Leading and trailing slashes are ignored: callers never pass absolute paths.
 */
class RelativePath private constructor(val segments: List<String>) {

    val isRoot: Boolean get() = segments.isEmpty()

    val name: String get() = segments.last()

    val parent: RelativePath get() = RelativePath(segments.dropLast(1))

    override fun toString(): String = segments.joinToString("/")

    override fun equals(other: Any?): Boolean = other is RelativePath && other.segments == segments
    override fun hashCode(): Int = segments.hashCode()

    companion object {
        private val WINDOWS_DRIVE = Regex("^[A-Za-z]:.*")

        fun parse(raw: String): RelativePath {
            if (raw.any { it.isISOControl() || it == '\\' }) throw UnsafePathException("Pfad enthält unzulässige Zeichen: $raw")
            val segments = raw.split('/').filter { it.isNotBlank() }
            if (segments.any { it == "." || it == ".." }) throw UnsafePathException("Path-Traversal erkannt: $raw")
            if (segments.firstOrNull()?.let(WINDOWS_DRIVE::matches) == true) throw UnsafePathException("Absoluter Pfad nicht erlaubt: $raw")
            return RelativePath(segments)
        }
    }
}
