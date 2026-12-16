package de.topicelite.admin_panel.discord

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * What the bot writes names no community: names come from the settings (`{panel.name}`, `{server.name}`)
 * and the Discord templates. Checks the string literals of the Kotlin sources under `discord/`.
 */
class NeutralDiscordTextTest {

    @Test
    fun `strings under discord name no community`() {
        val found = File(DISCORD_SOURCES).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    val literals = STRING_LITERAL.findAll(line).map { it.value }
                    if (literals.any(OLD_NAMES::containsMatchIn)) "${file.invariantSeparatorsPath}:${index + 1} ${line.trim()}" else null
                }
            }
            .toList()
        assertEquals(emptyList(), found)
    }

    private companion object {
        const val DISCORD_SOURCES = "src/main/kotlin/de/topicelite/admin_panel/discord"
        val STRING_LITERAL = Regex("\"(?:[^\"\\\\]|\\\\.)*\"")
        val OLD_NAMES = Regex("bl[a]ckleaf|\"B[L] \\|", RegexOption.IGNORE_CASE)
    }
}
