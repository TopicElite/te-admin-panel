package de.topicelite.admin_panel.settings

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameUiSettingsTest {

    @Test
    fun `the accent is a six digit color`() {
        listOf("#56b530", "#9FB0C6", "#000000").forEach { assertNull(GameUiTheme.accentProblem(it), it) }
        listOf("", "#fff", "56b530", "#12345g", "#1234567", "red", "#123456; } body { display: none").forEach {
            assertNotNull(GameUiTheme.accentProblem(it), it)
            assertTrue(GameUiSettings.ACCENT.parse(it).isFailure, it)
        }
    }

    @Test
    fun `the logo is an https address or a plain file name`() {
        listOf(
            "https://cdn.example.com/logo.png", "https://example.com/a/b.svg?v=2", "logo.png", "Server_Logo-2.webp", "a.jpeg", "x.svg",
        ).forEach { assertNull(GameUiTheme.logoProblem(it), it) }
        listOf(
            "http://cdn.example.com/logo.png", "../x.png", "logo/x.png", "/logo.png", "..png", ".hidden.png", "logo.gif", "logo.PNG.exe",
            "javascript:alert(1)", "nui://te_bridge/ui/logo/logo.png", "https://user:pw@example.com/l.png", "https://",
            "https://example.com/a\").png", "https://example.com/a'b.png", "https://example.com/a b.png", "a".repeat(70) + ".png",
        ).forEach { assertNotNull(GameUiTheme.logoProblem(it), it) }
    }

    @Test
    fun `the scale stays between 0_75 and 1_5`() {
        listOf("0.75", "1", "1.0", "1.25", "1.5").forEach { assertNull(GameUiTheme.scaleProblem(it), it) }
        listOf("0.7", "1.51", "2", "0", "-1", "1,2", "abc", "", "1.2345", "NaN", "1e0").forEach { assertNotNull(GameUiTheme.scaleProblem(it), it) }
    }

    @Test
    fun `currency and number locale follow their formats`() {
        listOf("USD", "EUR").forEach { assertNull(GameUiTheme.currencyProblem(it), it) }
        listOf("usd", "EURO", "E1R", "").forEach { assertNotNull(GameUiTheme.currencyProblem(it), it) }
        listOf("de-DE", "en-US", "fr", "fil").forEach { assertNull(GameUiTheme.numberLocaleProblem(it), it) }
        listOf("de_DE", "DE-de", "de-de", "german", "de-DEU", "").forEach { assertNotNull(GameUiTheme.numberLocaleProblem(it), it) }
    }

    @Test
    fun `choices take only their options`() {
        assertTrue(GameUiSettings.FONT.parse("dm-sans").isSuccess)
        assertTrue(GameUiSettings.FONT.parse("comic-sans").isFailure)
        assertTrue(GameUiSettings.MOTION.parse("reduced").isSuccess)
        assertTrue(GameUiSettings.GLOW.parse("true").isFailure)
        assertTrue(GameUiSettings.INTERACTION.parse("prompt").isSuccess)
        assertTrue(GameUiSettings.INTERACTION.parse("E").isFailure)
    }

    @Test
    fun `every game UI setting is optional and on its own tab`() {
        assertEquals(GameUiSettings.all, SettingsRegistry.inCategory(SettingCategory.GAME_UI))
        GameUiSettings.all.forEach {
            assertNull(it.default, it.key)
            assertTrue(it.key.startsWith(GameUiSettings.PREFIX), it.key)
        }
    }

    @Test
    fun `nothing set gives an empty theme`() {
        assertEquals(emptyMap(), GameUiTheme.toJson(TestSettings.service()))
    }

    @Test
    fun `the theme carries only the set fields under their shared names`() {
        val settings = TestSettings.service(
            GameUiSettings.ACCENT to "#56B530",
            GameUiSettings.MOTION to "reduced",
            GameUiSettings.SCALE to "1.25",
            GameUiSettings.NUMBER_LOCALE to "de-DE",
            GameUiSettings.INTERACTION to "prompt",
        )

        assertEquals(
            mapOf("accent" to "#56b530", "motion" to "reduced", "scale" to 1.25, "numberLocale" to "de-DE", "interaction" to "prompt"),
            GameUiTheme.toJson(settings),
        )
    }

    @Test
    fun `a cleared setting leaves the theme`() {
        val settings = TestSettings.service(GameUiSettings.FONT to "dm-sans", GameUiSettings.LOGO to "logo.png", GameUiSettings.CURRENCY to "EUR")

        settings.update(GameUiSettings.FONT, "", "Test")

        assertEquals(mapOf("logo" to "logo.png", "currency" to "EUR"), GameUiTheme.toJson(settings))
    }

    @Test
    fun `an invalid value is not stored`() {
        val settings = TestSettings.service()

        assertNotNull(settings.update(GameUiSettings.LOGO, "../x.png", "Test"))
        assertNotNull(settings.update(GameUiSettings.SCALE, "3", "Test"))
        assertEquals(emptyMap(), GameUiTheme.toJson(settings))
    }
}
