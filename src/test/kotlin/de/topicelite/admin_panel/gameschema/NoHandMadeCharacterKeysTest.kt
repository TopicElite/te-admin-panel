package de.topicelite.admin_panel.gameschema

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Character keys are taken apart and built only through the server's format (`CharacterIdFormat`, `CharacterIds`,
 * in Lua `te_bridge/server/framework/characterid.lua`), never by hand: the ESX form `char<n>:<license>` is only one
 * of many (`{license}`, `{citizenid}`, an own prefix). Licenses go through `LicenseIds`.
 */
class NoHandMadeCharacterKeysTest {

    @Test
    fun `no code splits or builds character keys by hand`() {
        val found = ROOTS
            .flatMap { File(it).walkTopDown().filter { f -> f.isFile && f.extension in EXTENSIONS && f.invariantPath() !in ALLOWED } }
            .flatMap { file -> file.readLines().mapIndexed { index, line -> Triple(file.invariantPath(), index + 1, line) } }
            .filterNot { (_, _, text) -> text.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("--") } }
            .flatMap { (path, line, text) -> FORBIDDEN.filter { it.containsMatchIn(text) }.map { "$path:$line ${text.trim()}" } }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `the patterns catch the old hand-made forms`() {
        listOf(
            """fiveMUser.activeChar!!.split(":").first().removePrefix("char").toInt()""",
            """val id = "char${'$'}charId:${'$'}hash"""",
            """Regex("^char(\\d+):")""",
            """identifier.substringAfter(":")""",
            """it.identifier.startsWith("char${'$'}{charNum}:")""",
            """tonumber(id:match("^char(%d+):"))""",
            """pattern="char\d+:[0-9a-fA-F]+"""",
            """c.id.esxSlot""",
        ).forEach { sample -> assertTrue(FORBIDDEN.any { it.containsMatchIn(sample) }, sample) }
        listOf("""val charIdentifier = id.value""", """format.slot(identifier)""", """removePrefix("discord:")""")
            .forEach { sample -> assertTrue(FORBIDDEN.none { it.containsMatchIn(sample) }, sample) }
    }

    private fun File.invariantPath() = path.replace('\\', '/')

    private companion object {
        val ROOTS = listOf("src/main/kotlin", "src/main/resources/templates", "src/main/resources/static/js", "te_bridge", "te_staff")
        val EXTENSIONS = setOf("kt", "html", "js", "lua")

        /** The only places that know what is inside a key. */
        val ALLOWED = setOf(
            "src/main/kotlin/de/topicelite/admin_panel/gameschema/CharacterIdFormat.kt",
            "src/main/kotlin/de/topicelite/admin_panel/gameschema/LicenseIds.kt",
            "te_bridge/server/framework/characterid.lua",
        )

        val FORBIDDEN = listOf(
            Regex("""removePrefix\("char"""),
            Regex("""startsWith\("char"""),
            Regex(""""char\$"""),
            Regex("""\^char"""),
            // The form the hand-made splitting used. Other prefixed texts (audit subjects, `license:`/`steam:` of the
            // import) split with the char ':' and stay allowed; licenses themselves go through LicenseIds.
            Regex("""\.split\(\s*":"\s*\)"""),
            Regex("""substring(After|Before)(Last)?\(\s*":""""),
            Regex("""pattern="char"""),
            Regex("""\besxSlot\b|CharacterId\.esx\(|extractCharNumber"""),
        )
    }
}
