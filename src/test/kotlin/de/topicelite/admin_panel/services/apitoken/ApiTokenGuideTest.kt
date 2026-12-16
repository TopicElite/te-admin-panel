package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.i18n.TestMessages
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Die KI-Anleitung: alle Platzhalter ersetzt, jeder Scope in der Tabelle, kein Token. */
class ApiTokenGuideTest {

    private val rendered = ApiTokenGuide.render(
        ApiTokenGuide.template(), "Example Panel", "https://panel.example.com/", "TE | Test",
        setOf(ApiTokenScope.DEPLOY_CREATE), LocalDateTime.of(2026, 11, 16, 18, 0),
    ) { TestMessages.german(it) }

    @Test
    fun `keine Platzhalter bleiben stehen`() {
        assertFalse(rendered.contains("{{"), rendered.lines().firstOrNull { it.contains("{{") })
    }

    @Test
    fun `Adresse ohne doppelten Schraegstrich`() {
        assertTrue(rendered.contains("https://panel.example.com/api/v1"))
        assertFalse(rendered.contains("com//"))
    }

    @Test
    fun `jeder Scope steht in der Tabelle, waehlbar nur der erlaubte`() {
        ApiTokenScope.entries.forEach { assertTrue(rendered.contains("`${it.key}`"), it.key) }
        assertTrue(rendered.lines().any { it.startsWith("| `deploy:create`") && it.endsWith("| ja |") })
        assertTrue(rendered.lines().any { it.startsWith("| `txadmin-test:console`") && it.endsWith("| nein |") })
    }

    @Test
    fun `die Tabelle steht in der Sprache der Vorlage`() {
        val line = rendered.lines().first { it.startsWith("| `deploy:create`") }
        assertTrue(line.contains("| Deploy-Anfragen |"), line)
        assertTrue(line.contains("| Deploy-Anfragen erstellen |"), line)
        assertFalse(rendered.contains("??api-token."), "no unresolved message key")
    }

    @Test
    fun `enthaelt keinen Token`() {
        assertFalse(Regex("tep_[0-9A-Za-z]{40}").containsMatchIn(rendered))
    }
}
