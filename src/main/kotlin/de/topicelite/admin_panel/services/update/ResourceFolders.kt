package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileMissingException
import de.topicelite.admin_panel.gameserver.files.FileType
import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.i18n.UiMessage

/** Where a resource lies below the resources folder of a server. */
sealed interface FolderLookup {
    data class Found(val folder: String) : FolderLookup
    data object Missing : FolderLookup
    data class Ambiguous(val folders: List<String>) : FolderLookup
}

/** The files of a resource folder: path → SHA-256, only for the paths asked for; every other file counts as present. */
data class FolderFiles(val hashes: Map<String, String>, val links: List<String>)

/**
 * Finds and reads resource folders through a [FileAccess] on the resources root. The folder te_bridge reports wins;
 * without it (older bridge) the panel looks like FXServer does: a folder named like the resource, below `[…]` category
 * folders only, at most [MAX_DEPTH] deep. Either way the manifest has to be there and carry the running version, so a
 * stale report or a second copy never gets written to.
 */
object ResourceFolders {
    const val MAX_DEPTH = 3
    private const val MAX_ENTRIES = 20_000
    private val VERSION = Regex("""(?m)^\s*version\s*\(?\s*['"]([^'"]{1,64})['"]""")

    /** The `version` of a manifest, `null` without one. */
    fun manifestVersion(manifest: String): String? = VERSION.find(manifest)?.groupValues?.get(1)?.trim()

    fun find(files: FileAccess, resource: String, reported: String?, runningVersion: String?): FolderLookup {
        if (reported != null && matches(files, reported, resource, runningVersion)) return FolderLookup.Found(reported)
        val found = search(files, "", resource, 0).filter { matches(files, it, resource, runningVersion) }
        return when (found.size) {
            0 -> FolderLookup.Missing
            1 -> FolderLookup.Found(found.single())
            else -> FolderLookup.Ambiguous(found)
        }
    }

    private fun matches(files: FileAccess, folder: String, resource: String, runningVersion: String?): Boolean {
        val path = runCatching { RelativePath.parse(folder) }.getOrNull() ?: return false
        if (path.isRoot || path.segments.last() != resource) return false
        val manifest = runCatching { files.read("$folder/${ResourceArchive.MANIFEST}", MANIFEST_MAX_BYTES).toString(Charsets.UTF_8) }.getOrNull()
            ?: return false
        return runningVersion == null || manifestVersion(manifest) == runningVersion
    }

    private fun search(files: FileAccess, folder: String, resource: String, depth: Int): List<String> {
        if (depth >= MAX_DEPTH) return emptyList()
        val children = runCatching { files.list(folder) }.getOrDefault(emptyList()).filter { it.type == FileType.DIRECTORY }
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        return children.filter { it.name == resource }.map { prefix + it.name } +
            children.filter { it.name.startsWith("[") && it.name.endsWith("]") }.flatMap { search(files, prefix + it.name, resource, depth + 1) }
    }

    /**
     * Every file below [folder] (relative to it), hashed only when it is in [hash]: hashing reads the file, over SSH
     * that is the slow part. Symlinks are listed apart; the update refuses to write through one.
     */
    fun read(files: FileAccess, folder: String, hash: Set<String>): FolderFiles {
        val out = LinkedHashMap<String, String>()
        val links = ArrayList<String>()
        fun walk(relative: String) {
            val entries = try {
                files.list(if (relative.isEmpty()) folder else "$folder/$relative")
            } catch (_: FileMissingException) {
                emptyList()
            }
            for (entry in entries) {
                if (out.size + links.size >= MAX_ENTRIES) {
                    throw UpdateException("More than $MAX_ENTRIES files in $folder", UiMessage("updates.error.too-many-files", folder, MAX_ENTRIES))
                }
                val path = if (relative.isEmpty()) entry.name else "$relative/${entry.name}"
                when (entry.type) {
                    FileType.DIRECTORY -> walk(path)
                    FileType.FILE -> out[path] = if (path in hash) files.openRead("$folder/$path").use(ArtifactDownloader::sha256) else ""
                    FileType.SYMLINK, FileType.OTHER -> links += path
                }
            }
        }
        walk("")
        return FolderFiles(out, links)
    }

    private const val MANIFEST_MAX_BYTES = 1024 * 1024
}
