package de.topicelite.admin_panel.discord

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * Discord roles, channels and users are chosen in the panel (`DiscordBindingService`), never written
 * into the code. Placeholders in examples use [SAMPLE_ID] or zeros.
 */
class NoFixedDiscordIdsTest {

    @Test
    fun `source and templates contain no Discord ids`() {
        val found = listOf("src/main/kotlin", "src/main/resources/templates", "src/main/resources/static/js", "src/main/resources/db", "script-modules", "te_staff", "te_bridge")
            .flatMap { File(it).walkTopDown().filter { f -> f.isFile && f.extension.lowercase() !in BINARY } }
            .flatMap { file -> file.readLines().mapIndexed { index, line -> Triple(file.path, index + 1, line) } }
            .flatMap { (path, line, text) -> SNOWFLAKE.findAll(text).map { it.value }.filter { it.trimEnd('L', 'l') !in ALLOWED }.map { "$path:$line $it" } }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `long literals are found`() {
        assertEquals(listOf("987654321098765432L"), SNOWFLAKE.findAll("val id = 987654321098765432L").map { it.value }.toList())
        assertEquals(emptyList(), SNOWFLAKE.findAll("val x = 12345L; val v = 1.987654321098765432").map { it.value }.toList())
    }

    private companion object {
        /** A Kotlin `Long` literal (`…L`) counts too: it slipped through before. */
        val SNOWFLAKE = Regex("""(?<![\w.])\d{17,20}[lL]?(?![\w.])""")
        const val SAMPLE_ID = "123456789012345678"
        val ALLOWED = setOf(SAMPLE_ID, "000000000000000000")
        val BINARY = setOf("png", "jpg", "jpeg", "gif", "webp", "ico", "ttf", "otf", "woff", "woff2", "ogg", "mp3", "wav")
    }
}
