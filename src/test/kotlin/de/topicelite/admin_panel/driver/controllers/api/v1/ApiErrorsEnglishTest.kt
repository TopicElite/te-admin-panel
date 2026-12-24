package de.topicelite.admin_panel.driver.controllers.api.v1

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The API answers in English only (programs and AI tools read it). Reads the string literals of everything that writes
 * an API answer, and keeps the services whose checks the API passes on from throwing a plain sentence again:
 * they throw `InvalidInputException` with a message key, which pages translate and the API renders in English.
 */
class ApiErrorsEnglishTest {

    @Test
    fun `no API answer holds a German text`() {
        val answers = File("$MAIN/driver/controllers/api/v1").walkTopDown().filter { it.extension == "kt" }.toList() +
            listOf("services/apitoken/ApiErrors.kt", "services/apitoken/ApiTokenAuthenticationFilter.kt", "configs/SecurityConfig.kt", "utils/ConfirmName.kt")
                .map { File("$MAIN/$it") }
        assertTrue(answers.size > 10, "the API controllers are where the test looks")
        val found = answers.flatMap { file -> file.readLines().filter(::isGerman).map { "${file.name}: ${it.trim()}" } }
        // The rest of the token service writes the usage log, not answers
        val refusals = File("$MAIN/services/apitoken/ApiTokenService.kt").readText().split("AuthResult.Denied(").drop(1).map { it.substringBefore(")\n") }
        assertTrue(refusals.size > 5)
        assertEquals(emptyList(), found + refusals.filter(::isGerman))
    }

    @Test
    fun `the check finds German and lets English through`() {
        listOf("""x("Token unbekannt.")""", """x("Höchstens 5")""", """x("darf nicht leer sein")""", """x("Feld „a“")""").forEach { assertTrue(isGerman(it), it) }
        listOf("""x("Unknown token.")""", """x("Field “a”: must be a text")""", """x(a) // nicht wichtig""").forEach { assertTrue(!isGerman(it), it) }
    }

    @Test
    fun `inventory checks carry a message key instead of a sentence`() {
        val found = listOf("ItemDefinitionService", "ShopCraftingService", "LuaGeneratorService", "ShopLuaGenerator", "LuaData", "LuaText")
            .flatMap { name -> PLAIN_CHECK.findAll(File("$MAIN/services/fivem/$name.kt").readText()).map { "$name: ${it.value}" } }
        assertEquals(emptyList(), found, "use requireInput/InvalidInputException with a UiMessage")
    }

    private fun isGerman(line: String): Boolean = LITERAL.findAll(line).any { GERMAN.containsMatchIn(it.value) }

    private companion object {
        const val MAIN = "src/main/kotlin/de/topicelite/admin_panel"
        val LITERAL = Regex("\"(?:\\\\.|[^\"\\\\])*\"")
        val GERMAN = Regex(
            "[äöüÄÖÜß„]|\\b(?:nicht|kein|keine|keinen|der|die|das|den|dem|und|oder|mit|ist|sind|wurde|wird|bitte|darf|fehlt|" +
                "erlaubt|erst|dann|danach|unbekannt|unbekannte|ungültig|Pflichtfeld|Liste|Zahl|Zeichen|Feld|Felder|Recht|" +
                "verwalten|ansehen|gespeichert|Anfrage|Anfragen|abgelaufen|widerrufen|Stunde|erneut)\\b",
        )
        val PLAIN_CHECK = Regex("\\brequire\\(|\\bIllegalArgumentException\\(")
    }
}
