package de.topicelite.admin_panel.services.update

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue

/** What happens to one file of the resource folder. */
enum class FileAction {
    /** In the new release, not on the server: created. */
    CREATE,

    /** Shipped file the operator left as shipped: replaced by the new one. */
    REPLACE,

    /** Already as in the new release. */
    UNCHANGED,

    /** Shipped file the operator changed, or an own file the release now ships too: the choice decides. */
    CONFLICT,

    /** Removed from the release and left as shipped: deleted. */
    DELETE,

    /** Removed from the release, but changed by the operator: stays. */
    KEEP_CHANGED,

    /** Matches a protection rule: stays whatever the release brings. */
    KEEP_PROTECTED,
}

/** A file of the plan; [choice] only for [FileAction.CONFLICT]: `true` = take the new file (the own one stays in the backup). */
@JsonIgnoreProperties(ignoreUnknown = true)
data class PlannedFile(
    val path: String,
    val action: FileAction,
    /** The rule a [FileAction.KEEP_PROTECTED] file matched, for the page. */
    val rule: String? = null,
    /** The new release brings this file too (a protected or changed one): its template is not taken. */
    val inRelease: Boolean = false,
    val takeNew: Boolean = false,
) {
    /** The file is written from the new archive. */
    @get:JsonIgnore
    val writes: Boolean get() = action == FileAction.CREATE || action == FileAction.REPLACE || action == FileAction.CONFLICT && takeNew
}

/**
 * The file plan of one update: N = the new archive, O = the
 * archive of the running version (when it is still released), C = the folder on the server. Operator files never go:
 * a file only the server has stays, protected files stay, a changed shipped file is a conflict that defaults to "keep".
 * Without O nothing is deleted and every file of N is written, except protected ones.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class ResourceUpdatePlan(
    val files: List<PlannedFile> = emptyList(),
    /** Files only the server has (operator files), counted, never touched. */
    val operatorFiles: Int = 0,
    /** No archive of the running version: nothing is deleted, every shipped file is written. */
    val withoutOld: Boolean = false,
    /** Release and digest of the archive of the running version the plan compared with, to plan again at install. */
    val oldTag: String? = null,
    val oldSha256: String? = null,
) {
    @get:JsonIgnore val writes: List<PlannedFile> get() = files.filter { it.writes }
    @get:JsonIgnore val deletes: List<PlannedFile> get() = files.filter { it.action == FileAction.DELETE }
    @get:JsonIgnore val conflicts: List<PlannedFile> get() = files.filter { it.action == FileAction.CONFLICT }
    @get:JsonIgnore val kept: List<PlannedFile> get() = files.filter { it.action == FileAction.KEEP_PROTECTED || it.action == FileAction.KEEP_CHANGED }

    /** The same plan with the person's choice per conflict: [takeNew] = paths whose new file is taken. */
    fun choose(takeNew: Set<String>): ResourceUpdatePlan =
        copy(files = files.map { if (it.action == FileAction.CONFLICT) it.copy(takeNew = it.path in takeNew) else it })

    fun toJson(): String = mapper.writeValueAsString(this)

    companion object {
        private val mapper = jacksonObjectMapper()

        fun fromJson(json: String?): ResourceUpdatePlan? = json?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readValue<ResourceUpdatePlan>(it) }.getOrNull() }

        /**
         * [current] = SHA-256 per file in the folder (only for paths in N or O; other files of the folder may be
         * listed with any value), [old] = `null` without the archive of the running version.
         */
        fun of(newFiles: Map<String, String>, old: Map<String, String>?, current: Map<String, String>, rules: KeepRules): ResourceUpdatePlan {
            val planned = ArrayList<PlannedFile>()
            var operator = 0
            val paths = (newFiles.keys + old.orEmpty().keys + current.keys).toSortedSet()
            for (path in paths) {
                val inNew = newFiles[path]
                val inOld = old?.get(path)
                val onServer = current[path]
                val rule = rules.match(path)
                when {
                    rule != null && onServer != null -> planned += PlannedFile(path, FileAction.KEEP_PROTECTED, rule, inRelease = inNew != null)
                    rule != null && inNew != null -> planned += PlannedFile(path, FileAction.CREATE, rule)
                    rule != null -> Unit
                    inNew != null -> planned += newFile(path, inNew, inOld, onServer, old != null)
                    inOld != null && onServer != null ->
                        planned += PlannedFile(path, if (onServer == inOld) FileAction.DELETE else FileAction.KEEP_CHANGED)
                    onServer != null && inOld == null -> operator++
                }
            }
            return ResourceUpdatePlan(planned, operator, withoutOld = old == null)
        }

        private fun newFile(path: String, inNew: String, inOld: String?, onServer: String?, haveOld: Boolean): PlannedFile = when {
            onServer == null -> PlannedFile(path, FileAction.CREATE)
            onServer == inNew -> PlannedFile(path, FileAction.UNCHANGED)
            !haveOld -> PlannedFile(path, FileAction.REPLACE)
            inOld != null && onServer == inOld -> PlannedFile(path, FileAction.REPLACE)
            else -> PlannedFile(path, FileAction.CONFLICT, inRelease = true)
        }
    }
}

/**
 * Files that stay as they are on every update: the operator's settings, generated files, runtime leftovers, plus what
 * the resource names itself in its manifest (`te_update_keep { '<glob>', … }`, read from the **new** archive). The fixed
 * list stays as the fallback for resources whose manifest does not say it yet.
 */
class KeepRules(private val resource: String, manifestGlobs: List<String> = emptyList()) {
    private val rules: List<Pair<String, Regex>> = (FIXED + (FIXED_PER_RESOURCE[resource].orEmpty()) + manifestGlobs.map { it to it })
        .map { (label, glob) -> label to Globs.toRegex(glob) }

    private val exceptions: List<Regex> = EXCEPTIONS[resource].orEmpty().map(Globs::toRegex)

    /** The rule [path] matches, `null` when it is an ordinary file. */
    fun match(path: String): String? {
        if (exceptions.any { it.matches(path) }) return null
        return rules.firstOrNull { it.second.matches(path) }?.first
    }

    companion object {
        private val FIXED: List<Pair<String, String>> = listOf(
            "config.lua" to "config.lua",
            "config/config.lua" to "config/config.lua",
            "*.local.lua" to "**/*.local.lua",
            "node_modules" to "**/node_modules/**",
            ".env" to "**/.env*",
            "*.log" to "**/*.log",
        )
        private val FIXED_PER_RESOURCE: Map<String, List<Pair<String, String>>> = mapOf(
            "te_bridge" to listOf("custom/" to "custom/**", "generated/" to "generated/**"),
            "te_garage" to listOf("config/garages.lua" to "config/garages.lua"),
        )
        private val EXCEPTIONS: Map<String, List<String>> = mapOf("te_bridge" to listOf("custom/README.lua"))

        private val KEEP_ENTRY = Regex("""te_update_keep\s*(\{[^}]*}|\(?\s*(['"])[^'"\n]*\2\s*\)?)""")
        private val QUOTED = Regex("""(['"])([^'"\n]*)\1""")
        private val COMMENT = Regex("""--[^\n]*""")
        private const val MAX_GLOBS = 50

        /** The globs of `te_update_keep` in a manifest; invalid ones are left out ([Globs.problem]). */
        fun fromManifest(manifest: String): List<String> {
            val text = manifest.replace(COMMENT, "")
            return KEEP_ENTRY.findAll(text)
                .flatMap { QUOTED.findAll(it.groupValues[1]).map { q -> q.groupValues[2].trim() } }
                .filter { Globs.problem(it) == null }
                .distinct()
                .take(MAX_GLOBS)
                .toList()
        }
    }
}

/** `*` = any characters within one folder name, `**` = any number of folders, `?` = one character. */
object Globs {
    /** Why [glob] is not acceptable (absolute, `..`, backslash, empty), `null` when it is. */
    fun problem(glob: String): String? = when {
        glob.isBlank() -> "empty"
        glob.startsWith("/") || glob.contains('\\') || Regex("^[A-Za-z]:").containsMatchIn(glob) -> "absolute or with a backslash"
        glob.split('/').any { it == ".." || it == "." || it.isEmpty() } -> "with . or .. or an empty folder name"
        glob.any { it.isISOControl() } -> "with control characters"
        else -> null
    }

    fun toRegex(glob: String): Regex {
        val out = StringBuilder("^")
        val parts = glob.split('/')
        parts.forEachIndexed { index, part ->
            val last = index == parts.lastIndex
            if (part == "**") {
                out.append(if (last) ".*" else "(?:[^/]+/)*")
                return@forEachIndexed
            }
            part.forEach { c ->
                when (c) {
                    '*' -> out.append("[^/]*")
                    '?' -> out.append("[^/]")
                    else -> out.append(Regex.escape(c.toString()))
                }
            }
            if (!last) out.append('/')
        }
        return Regex(out.append('$').toString())
    }
}
