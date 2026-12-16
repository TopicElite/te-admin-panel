package de.topicelite.admin_panel.modules

import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import kotlin.test.assertEquals

/**
 * Script modules stay separable (docs/modules.md#script-modules): the public export ships only some module
 * folders, so the core must build and work without any of them.
 *
 * 1. No file of the core (`src/`) names a script module's package.
 * 2. No core template or script, and no core Kotlin string, names a route, a right or a message key of a script module;
 *    the core gets such values only from the registers ([ModuleRegistry], page slots).
 * 3. A module folder uses another module (its package or a right, comments aside) only when its [PanelModule.requires]
 *    lists it. Links to another module's pages are fine: they lead to a 404 page or stay hidden while it is off.
 * 4. No schema profile of the core (`src/main/resources/game-schema/`) belongs to the resource of a script module
 *    ([PanelModule.script], by `key` or `resources`): such a profile lives in the module folder and leaves with it.
 *
 * Runs with every module folder present; in the export it has less to check, not less to pass.
 */
class ScriptModuleBoundaryTest {

    private val packageRoot = ModuleRegistry.PACKAGE

    /** One registered script module with its folder and what the core must not name. */
    private class Folder(val dir: File, val pkg: String, val module: ScriptModule) {
        val keys: Set<String> = module.modules.map { it.key }.toSet()
        val requires: Set<String> = module.modules.flatMap { it.requires }.toSet() - keys
        val rights: Set<String> = module.permissions.map { it.key }.toSet()
        val routes: Set<String> = module.modules.flatMap { it.routes }.mapNotNull(::routeToken).toSet()
        val messageKeys: Set<String> = dir.resolve("src/main/resources/i18n").listFiles { f -> f.extension == "properties" }
            .orEmpty().flatMap { file -> Properties().apply { file.reader(Charsets.UTF_8).use(::load) }.stringPropertyNames() }.toSet()
    }

    private val folders: List<Folder> = ModuleRegistry.scriptModules.map { module ->
        val pkg = module.javaClass.packageName
        val path = "src/main/kotlin/" + pkg.replace('.', '/')
        val dir = File("script-modules").listFiles { f -> f.isDirectory }.orEmpty().firstOrNull { it.resolve(path).isDirectory }
            ?: error("No folder under script-modules/ holds the package $pkg")
        Folder(dir, pkg, module)
    }

    @Test
    fun `the core never names a script module package`() {
        val pattern = Regex(Regex.escape(packageRoot) + "\\.\\w")
        val hits = files(File("src"), "kt", "kts", "html", "js", "properties", "yaml", "yml")
            .filter { pattern.containsMatchIn(it.readText()) }.map { it.path }
        assertEquals(emptyList(), hits)
    }

    @Test
    fun `core templates, scripts and Kotlin strings name no route, right or message key of a script module`() {
        // Read once: every folder checks the same core files
        val templates = (files(File("src/main/resources/templates"), "html") + files(File("src/main/resources/static/js"), "js"))
            .associate { it.path to it.readText() }
        val kotlin = files(File("src/main/kotlin"), "kt").associate { it.path to it.readText() }
        val hits = folders.flatMap { folder ->
            val inTemplates = templates.flatMap { (path, text) ->
                (folder.routes + folder.rights + folder.messageKeys).filter { containsToken(text, it) }.map { "$path: $it" }
            }
            val inKotlin = kotlin.flatMap { (path, text) ->
                (folder.rights + folder.messageKeys).filter { text.contains("\"$it\"") }.map { "$path: $it" }
            }
            inTemplates + inKotlin
        }
        assertEquals(emptyList(), hits.sorted())
    }

    @Test
    fun `a module folder uses another module only when it requires it`() {
        val hits = folders.flatMap { folder ->
            val text = files(folder.dir.resolve("src"), "kt", "html", "js").associate { it.path to withoutComments(it.readText()) }
            folders.filter { it !== folder && it.keys.none { key -> key in folder.requires } }.flatMap { other ->
                val names = listOf("${other.pkg}.") + other.rights
                text.flatMap { (path, content) -> names.filter { containsToken(content, it) }.map { "$path names ${other.keys}: $it" } }
            }
        }
        assertEquals(emptyList(), hits.sorted())
    }

    @Test
    fun `no core schema profile belongs to the resource of a script module`() {
        val scripts = ModuleRegistry.scriptModules.flatMap { it.modules }.mapNotNull { it.script }.toSet()
        val hits = files(File("src/main/resources/game-schema"), "yml", "yaml").flatMap { file ->
            val text = file.readText()
            val key = Regex("""(?m)^key:\s*["']?([\w.-]+)""").find(text)?.groupValues?.get(1)
            val resources = Regex("""(?m)^resources:\s*\[(.*)]""").find(text)?.groupValues?.get(1)
                ?.split(',')?.map { it.trim().trim('"', '\'') }?.filter { it.isNotEmpty() }.orEmpty()
            (listOfNotNull(key) + resources).filter { it in scripts }.map { "${file.path}: $it" }
        }
        assertEquals(emptyList(), hits.sorted())
    }

    private fun files(root: File, vararg extensions: String): List<File> =
        if (!root.isDirectory) emptyList()
        else root.walkTopDown().filter { it.isFile && it.extension in extensions }.toList()

    private fun withoutComments(text: String): String = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(?m)^\s*//.*$"""), "")

    /**
     * [token] as a whole word: not part of a longer route, key or identifier. The plain `contains` first: building a
     * regex for every file and every message key of every module took over a minute of each CI run.
     */
    private fun containsToken(text: String, token: String): Boolean =
        text.contains(token) && Regex("(?<![\\w.-])" + Regex.escape(token) + "(?![\\w-])").containsMatchIn(text)

    private companion object {
        /**
         * The literal part of a route pattern: `/fivem/coinshop` plus the trailing double wildcard becomes `/fivem/coinshop`;
         * with a wildcard inside, the part after it (the faction-ban route gives `/faction-ban`). `null` when nothing
         * distinctive is left. (No double-star path in this comment: it would open a nested block comment.)
         */
        fun routeToken(pattern: String): String? {
            val path = pattern.removeSuffix("/**").removeSuffix("/*")
            val token = if ('*' in path) path.substringAfterLast('*') else path
            return token.takeIf { it.length > 1 }
        }
    }
}
