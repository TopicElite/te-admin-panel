package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * Before the panel writes a generated file into a resource (file route): does the resource exist, and does it
 * load the file? A wrong path used to write into nowhere and report success (incident 09.08.2026, plan 2.15).
 *
 * A file counts as loaded when an entry of `fxmanifest.lua` (or `__resource.lua`) of its resource matches it
 * (a glob with one or two stars, or the exact path). In `ox_inventory/data/` that is not enough: ox only loads its
 * own data files by name; any other file there must be named in `data/items.lua` (the stub of te_bridge loads
 * `data/te_panel_items.lua` this way).
 */
object ResourceLoadCheck {
    sealed interface Result {
        data object Loaded : Result

        /** No resource on the path: the script is not installed on this server. */
        data class NoResource(val message: UiMessage) : Result

        /** The resource exists but does not load the file: writing would have no effect. */
        data class NotLoaded(val message: UiMessage) : Result
    }

    private val MANIFESTS = listOf("fxmanifest.lua", "__resource.lua")
    private val QUOTED = Regex("""['"]([^'"\n]+)['"]""")
    private const val OX = "ox_inventory"
    private val OX_OWN_DATA = setOf(
        "items", "weapons", "shops", "stashes", "crafting", "vehicles", "licenses", "evidence", "animations",
    ).map { "data/$it.lua" }.toSet()

    /**
     * Whether [relativePath] (below `resources/`) is loaded by its resource. [read] returns the text of a file
     * below `resources/` or `null` when it does not exist.
     */
    fun check(relativePath: String, read: (String) -> String?): Result {
        val parts = relativePath.trim('/').split('/')
        if (parts.size < 2) return Result.NoResource(UiMessage("inventory.load-check.no-resource-folder", relativePath))
        // The resource is the deepest folder above the file with a manifest: categories like [ox] have none.
        val found = (parts.size - 1 downTo 1).firstNotNullOfOrNull { depth ->
            val folder = parts.take(depth).joinToString("/")
            MANIFESTS.firstNotNullOfOrNull { manifest -> read("$folder/$manifest")?.let { Triple(folder, parts[depth - 1], it) } }
        } ?: return Result.NoResource(UiMessage("inventory.load-check.no-resource", relativePath))
        val (folder, resource, manifest) = found
        val inResource = relativePath.trim('/').removePrefix("$folder/")
        if (resource == OX && inResource.startsWith("data/") && inResource !in OX_OWN_DATA) {
            val loader = read("$folder/data/items.lua").orEmpty()
            val name = inResource.removePrefix("data/").removeSuffix(".lua")
            return if (loader.contains(name)) Result.Loaded
            else Result.NotLoaded(UiMessage("inventory.load-check.no-stub", inResource))
        }
        val entries = QUOTED.findAll(manifest).map { it.groupValues[1] }.toList()
        if (entries.any { glob(it).matches(inResource) }) return Result.Loaded
        return Result.NotLoaded(UiMessage("inventory.load-check.not-in-manifest", resource, inResource))
    }

    /** fxmanifest globs: `*` = within one folder, `**` = any depth. */
    internal fun glob(pattern: String): Regex {
        val out = StringBuilder()
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '*' && pattern.getOrNull(i + 1) == '*' -> {
                    out.append(".*")
                    i++
                    if (pattern.getOrNull(i + 1) == '/') i++
                }
                c == '*' -> out.append("[^/]*")
                c == '?' -> out.append("[^/]")
                else -> out.append(Regex.escape(c.toString()))
            }
            i++
        }
        return Regex(out.toString())
    }
}
