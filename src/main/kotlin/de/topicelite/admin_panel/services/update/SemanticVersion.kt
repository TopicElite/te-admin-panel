package de.topicelite.admin_panel.services.update

/**
 * A version after Semantic Versioning 2.0 (`1.2.3`, `1.2.3-rc.1`, `0.1.0-SNAPSHOT`), ordered by its rules:
 * a pre-release is older than the release of the same number, so `1.2.3-SNAPSHOT < 1.2.3`. Build metadata
 * (`+…`) is dropped, a leading `v` (release tags) is accepted.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: List<String> = emptyList(),
) : Comparable<SemanticVersion> {

    val isPreRelease: Boolean get() = preRelease.isNotEmpty()

    /** A development build from the sources (`-SNAPSHOT`), not a published release. */
    val isSnapshot: Boolean get() = preRelease.any { it.equals(SNAPSHOT, ignoreCase = true) }

    override fun compareTo(other: SemanticVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
            .takeIf { it != 0 } ?: comparePreRelease(preRelease, other.preRelease)

    override fun toString(): String =
        "$major.$minor.$patch" + if (isPreRelease) preRelease.joinToString(".", prefix = "-") else ""

    companion object {
        private const val SNAPSHOT = "SNAPSHOT"
        private const val MAX_LENGTH = 64
        private val PATTERN = Regex(
            "[vV]?(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})\\.(0|[1-9]\\d{0,8})" +
                "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?",
        )

        /** `null` for anything that is no version, so a broken tag or `@version@` never counts as newer. */
        fun parse(text: String?): SemanticVersion? {
            val trimmed = text?.trim()?.takeIf { it.length <= MAX_LENGTH } ?: return null
            val match = PATTERN.matchEntire(trimmed) ?: return null
            val (major, minor, patch, pre) = match.destructured
            val identifiers = pre.takeIf { it.isNotEmpty() }?.split('.').orEmpty()
            if (identifiers.any { it.length > 1 && it.startsWith('0') && it.all(Char::isDigit) }) return null
            return SemanticVersion(major.toInt(), minor.toInt(), patch.toInt(), identifiers)
        }

        /** No pre-release ranks higher; otherwise identifier by identifier, numbers below text, shorter below longer. */
        private fun comparePreRelease(a: List<String>, b: List<String>): Int {
            if (a.isEmpty() || b.isEmpty()) return b.size.coerceAtMost(1) - a.size.coerceAtMost(1)
            for (i in 0 until minOf(a.size, b.size)) {
                val result = compareIdentifier(a[i], b[i])
                if (result != 0) return result
            }
            return a.size.compareTo(b.size)
        }

        /** Numeric identifiers have no leading zeros ([parse]), so the longer one is the larger. */
        private fun compareIdentifier(a: String, b: String): Int {
            val numericA = a.all(Char::isDigit)
            val numericB = b.all(Char::isDigit)
            return when {
                numericA && numericB -> compareValuesBy(a, b, { it.length }, { it })
                numericA -> -1
                numericB -> 1
                else -> a.compareTo(b)
            }
        }
    }
}
