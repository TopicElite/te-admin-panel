package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * The one place that decides whether a path may be touched. Implementations only report what is on
 * disk ([probe]) and act on absolute paths that passed the check, with all symlinks already resolved.
 */
abstract class GuardedFileAccess(
    protected val root: String,
    private val symlinks: SymlinkPolicy,
) : FileAccess {

    /**
     * [existingSegments] counts the leading segments that exist (a dangling symlink exists), [existingReal]
     * is the resolved path of the deepest one, `null` when it cannot be resolved. Always with `/`.
     */
    protected data class Probe(val rootReal: String?, val existingSegments: Int, val existingReal: String?)

    private data class Location(val absolute: String, val exists: Boolean)

    /** One [Probe] per path, in the same order. */
    protected abstract fun probe(paths: List<RelativePath>): List<Probe>
    protected abstract fun listAt(absolute: String): List<FileInfo>
    protected abstract fun readAt(absolute: String, maxBytes: Int): ByteArray
    protected abstract fun writeAt(absolute: String, content: ByteArray, mode: WriteMode, permissionsLike: String?)
    protected abstract fun deleteAt(absolute: String)
    protected abstract fun createFoldersAt(absolute: String)
    protected abstract fun adoptPermissionsAt(absolute: String, ownerLike: String)

    final override fun list(path: String): List<FileInfo> = listAt(existing(path))

    final override fun read(path: String, maxBytes: Int): ByteArray = readAt(existing(path), maxBytes)

    final override fun write(path: String, content: ByteArray, mode: WriteMode, permissionsLike: String?) {
        val location = resolve(notRoot(path))
        val reference = permissionsLike?.let { resolve(RelativePath.parse(it)) }?.takeIf { it.exists }?.absolute
        writeAt(location.absolute, content, mode, reference)
    }

    final override fun exists(path: String): Boolean = resolve(RelativePath.parse(path)).exists

    final override fun isPresent(path: String): Boolean {
        val relative = notRoot(path)
        val (parent, entry) = probe(listOf(relative.parent, relative))
        judge(relative.parent, parent)
        return entry.existingSegments == relative.segments.size
    }

    final override fun realPath(path: String): String = existing(path)

    final override fun locate(path: String): String {
        val relative = notRoot(path)
        return join(resolve(relative.parent).absolute, listOf(relative.name))
    }

    final override fun delete(path: String) = deleteAt(locate(path))

    final override fun createFolders(path: String) = createFoldersAt(resolve(RelativePath.parse(path)).absolute)

    final override fun adoptPermissions(path: String) = adoptPermissionsAt(locate(path), existing(""))

    final override fun check(paths: List<String>): PathCheck {
        if (paths.isEmpty()) return PathCheck(emptyList(), emptyList())
        val relatives = paths.map(RelativePath::parse)
        val missing = mutableListOf<String>()
        val outside = mutableListOf<String>()
        probe(relatives).forEachIndexed { index, probe ->
            try {
                if (!judge(relatives[index], probe).exists) missing += paths[index]
            } catch (_: UnsafePathException) {
                outside += paths[index]
            }
        }
        return PathCheck(missing, outside)
    }

    private fun notRoot(path: String): RelativePath {
        val relative = RelativePath.parse(path)
        if (relative.isRoot) throw UnsafePathException("Der Stammordner selbst ist hier nicht erlaubt.")
        return relative
    }

    private fun existing(path: String): String {
        val location = resolve(RelativePath.parse(path))
        if (!location.exists) throw FileMissingException(path)
        return location.absolute
    }

    private fun resolve(path: RelativePath): Location = judge(path, probe(listOf(path)).single())

    /** Where [path] is on disk, or an exception when it may not be touched. */
    private fun judge(path: RelativePath, probe: Probe): Location {
        val rootReal = usableRoot(probe)
        val real = probe.existingReal?.takeIf { it.isNotEmpty() } ?: throw UnsafePathException("$path führt über einen kaputten Symlink.")
        requireSymlinksAllowed(path, real, join(rootReal, path.segments.take(probe.existingSegments)))
        requireInside(path, real, rootReal)
        val rest = path.segments.drop(probe.existingSegments)
        return Location(join(real, rest), exists = rest.isEmpty())
    }

    private fun usableRoot(probe: Probe): String {
        val rootReal = probe.rootReal?.takeIf { it.isNotEmpty() } ?: throw FileAccessException("Folder not found: $root", UiMessage("files.error.folder-missing", root))
        if (rootReal == "/") throw UnsafePathException("Der Stammordner zeigt auf das ganze Dateisystem: $root")
        return rootReal
    }

    /** [literal] is where the path would be without any symlink; a difference means it passed one. */
    private fun requireSymlinksAllowed(path: RelativePath, real: String, literal: String) {
        if (symlinks == SymlinkPolicy.FORBIDDEN && real != literal) {
            throw UnsafePathException("$path führt über einen Symlink — hier sind nur echte Dateien erlaubt.")
        }
    }

    private fun requireInside(path: RelativePath, real: String, rootReal: String) {
        if (real != rootReal && !real.startsWith("$rootReal/")) {
            throw UnsafePathException("Pfad führt über einen Symlink aus dem Ordner hinaus: $path")
        }
    }

    private fun join(base: String, segments: List<String>): String = (listOf(base) + segments).joinToString("/")
}
