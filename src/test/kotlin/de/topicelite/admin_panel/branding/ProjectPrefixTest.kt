package de.topicelite.admin_panel.branding

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * Nothing the project publishes carries the prefix of the community it came from: technical names use `TE`/`te_`
 * (JS objects `TEActions`, CSS variables `--te-*`, files `te-*.css`, tokens `tep_`, header `X-TE-API-Revision`,
 * Discord custom ids `te_cm_`). The same patterns run in the export check (scripts/publish/export.sh).
 *
 * The patterns are written with a character class (`b[l]`) so that this file does not match itself.
 */
class ProjectPrefixTest {

    @Test
    fun `published files carry no old project prefix`() {
        val hits = files().flatMap { file ->
            val path = file.relativeTo(ROOT).invariantSeparatorsPath
            file.readLines().withIndex().flatMap { (i, line) ->
                FORBIDDEN.flatMap { pattern -> pattern.findAll(line).toList() }
                    .filterNot { it.value.isAllowedScriptName() && !it.inPath(line) }
                    .map { "$path:${i + 1}: [${it.value}] ${line.trim().take(160)}" }
            }
        }.toList()
        assertEquals(emptyList<String>(), hits)
    }

    private fun files(): Sequence<File> = PUBLIC_ROOTS.asSequence()
        .map { File(ROOT, it) }
        .filter { it.exists() }
        .flatMap { root -> root.walkTopDown().filter { it.isFile } }
        .filterNot { file ->
            val path = file.relativeTo(ROOT).invariantSeparatorsPath
            PRIVATE_GUIDE.matches(file.name) || EXCLUDED.any { path.startsWith(it) } || path.isPrivateProvider() ||
                file.name == LOCK_FILE || !file.isText()
        }

    private fun File.isText(): Boolean =
        extension.lowercase() !in BINARY && readBytes().let { bytes -> bytes.none { it == 0.toByte() } }

    /** te_bridge/custom/ holds the operator's own providers; export.sh ships only its README.lua. */
    private fun String.isPrivateProvider(): Boolean = startsWith("te_bridge/custom/") && this != "te_bridge/custom/README.lua"

    private fun String.isAllowedScriptName(): Boolean = ALLOWED_SCRIPT_NAME.matches(this)

    @Test
    fun `a script name in a path is never excused`() {
        val line = "var path = \"[scripts]/b" + "l_tablet/config.lua\" // b" + "l_tablet stays allowed in prose"
        val hits = FORBIDDEN.flatMap { it.findAll(line).toList() }.filterNot { it.value.isAllowedScriptName() && !it.inPath(line) }
        assertEquals(listOf("b" + "l_tablet"), hits.map { it.value })
        assertEquals(1, hits.size)
    }

    private companion object {
        /**
         * A name in a path (a slash right before or after it) is a file the code would read or write: the list of
         * exceptions does not cover it (scripts/publish/export.sh checks the same).
         */
        fun MatchResult.inPath(line: String): Boolean =
            line.getOrNull(range.first - 1) in SLASHES || line.getOrNull(range.last + 1) in SLASHES

        val SLASHES = setOf('/', '\\')

        val ROOT = File(".").absoluteFile.normalize()

        /** What scripts/publish/public-paths lets through. */
        val PUBLIC_ROOTS = listOf(
            "src", "docs/handbook", "docs/hooks", "te_bridge", "te_staff", "te_jobs", "te_world", "script-modules", "deploy", "docker", ".github", "scripts/docs",
            "scripts/grafana", "README.md", "SECURITY.md", "CONTRIBUTING.md", "CODE_OF_CONDUCT.md", "build.gradle.kts",
            "settings.gradle.kts", "gradle.properties", "mkdocs.yml", "Dockerfile",
        ) + (File(ROOT, "docs").listFiles { f -> f.isFile && f.extension == "md" }?.map { "docs/${it.name}" } ?: emptyList())

        /** Third-party code, the operator's own settings and providers, and the schema profiles of unpublished scripts: export.sh never ships them. */
        val EXCLUDED = listOf("src/main/resources/static/vendor/", "te_bridge/config/config.lua", "te_staff/config/config.lua", "src/main/resources/game-schema/private/")

        /** Folder guides of the development repository; export.sh never ships them. Spelled as a pattern so the export check does not count it. */
        val PRIVATE_GUIDE = Regex("[C]LAUDE\\.md")

        /** npm lock file: its integrity hashes are random base64 and hit the patterns by chance (export.sh skips it too). */
        const val LOCK_FILE = "package-lock.json"

        val BINARY = setOf("png", "jpg", "jpeg", "gif", "webp", "ico", "woff", "woff2", "ttf", "otf", "jar", "zip", "ogg", "mp3")

        val FORBIDDEN = listOf(
            Regex("b[l]ackleaf", RegexOption.IGNORE_CASE),
            Regex("\\bb[i]rp\\b", RegexOption.IGNORE_CASE),
            // the old prefix followed by a capital or underscore; real words (BLOCK, BLUE, BLACK, BLOB …) stay allowed
            Regex("\\bB[L](?!OCK|UE|ACK|OB|IP|END|ANK|AST|UR|OOD|IZZARD)[A-Z_]\\w*"),
            Regex("\\bB[L]\\b"),
            Regex("\\bB[l][A-Z]\\w*"),
            Regex("\\bb[l][A-Z]\\w*"),
            Regex("--b[l]-[\\w-]*"),
            Regex("data-b[l]-[\\w-]*"),
            Regex("(?<![\\w-])b[l]-[a-z][\\w-]*(\\.(css|js))?"),
            Regex("\\bb[l]p_\\w*"),
            Regex("X-B[L]-[\\w-]*"),
            Regex("\\bb[l]_cm_\\w*"),
            // lower-case script names: allowed only from the list below
            Regex("(?<![A-Za-z0-9])(ina_)?b[l]_\\w*"),
        )

        /**
         * ⚠️ Exceptions until the core release: tables and resources of the community's own scripts, which the panel
         * still reads and writes. They left with the core release (modules in their own packages) and te_jobs/te_world
         * (`jobs`/`world` are gone from the list); the entry office is generic since (profile and provider private);
         * buyback shops and crafting have a path per server without a default. Whoever renames one of them deletes its
         * entry here. In a path ([inPath]) no exception applies.
         */
        val ALLOWED_SCRIPTS = listOf(
            "tablet", "phone", "apps", "instapic", "lifeinvader", "coinshop", "economy",
            "bossmenu", "creatorcode", "banking", "hud", "gps", "logs", "housing", "core",
            "lotterie", "mechanic", "tuner", "recycling", "repair", "airfix", "warteschlange", "autohaus", "territory",
            "heist", "gangwar", "drugs", "invoices",
        )

        val ALLOWED_SCRIPT_NAME = Regex(
            "b[l]_(${ALLOWED_SCRIPTS.joinToString("|")})(_\\w*)?|ina_b[l]_\\w+|B[l]Phone\\w*",
        )
    }
}
